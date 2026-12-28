package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.util.withLock
import me.kright.prostor.acoustics.CStructs.*
import me.kright.prostor.model.Placement

import java.lang.foreign.ValueLayout.{ADDRESS, JAVA_FLOAT, JAVA_INT}
import java.lang.foreign.{Arena, MemorySegment}
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.locks.ReentrantLock

/** All that stands and moves. Meshes are made by who brings them; the scene of the library is changed by the thread of the rays alone, and the mixer may look into it when it is not. */
private[acoustics] final class Walls(context: PhononContext) extends AutoCloseable {
  val scene: MemorySegment = {
    val settings = context.arena.allocate(sceneSettings)
    context.create("scene", target => PhononLibrary.sceneCreate.invokeExact(context.handle, settings, target): Int)
  }

  /** what rays meet, in the order of the library */
  @volatile var standing: Array[StandingMesh] = Array.empty
  @volatile var moving: Array[MovingBox] = Array.empty

  private val changes = new ConcurrentLinkedQueue[StandingMesh]
  /** of who makes meshes, and closes */
  private val making = new ReentrantLock
  /** of who takes boxes in or out: the loop, which does not wait until a mesh is made */
  private val listing = new ReentrantLock
  @volatile private var isClosed = false
  @volatile private var isChanging = false
  @volatile private var isLookedInto = false

  def areNone: Boolean = standing.length == 0 && moving.length == 0

  /** its tree is made here, a millisecond for a thousand triangles */
  def add(mesh: AcousticMesh, place: Placement): StandingMesh = making.withLock {
    val made = new StandingMesh(mesh, place, this)
    if (!isClosed && mesh.triangles > 0) {
      made.handle = create(mesh, place)
      changes.add(made)
    }
    made
  }

  def add(box: Pga3dAABB, material: AcousticMaterial, name: String): MovingBox = listing.withLock {
    val made = new MovingBox(name, box, material, this)
    moving = moving :+ made
    made
  }

  def remove(box: MovingBox): Unit = listing.withLock { moving = moving.filterNot(_ eq box) }

  def changed(mesh: StandingMesh): Unit = changes.add(mesh)

  def hasChanged: Boolean = !changes.isEmpty

  /** by the thread of the rays, between two runs */
  def applyChanges(): Unit = if (hasChanged) {
    // written before the other is read, and the mixer does it the other way round: one of the two sees the other
    isChanging = true
    while (isLookedInto) Thread.onSpinWait()
    var now = standing
    var mesh = changes.poll()
    while (mesh != null) {
      val handle = mesh.handle
      if (handle != null) {
        if (mesh.isWanted) {
          if (!mesh.isInScene) {
            PhononLibrary.meshAdd.invokeExact(handle, scene): Unit
            mesh.isInScene = true
            now = now :+ mesh
          }
        } else {
          if (mesh.isInScene) {
            PhononLibrary.meshRemove.invokeExact(handle, scene): Unit
            now = now.filterNot(_ eq mesh)
          }
          release(mesh, handle)
        }
      }
      mesh = changes.poll()
    }
    PhononLibrary.sceneCommit.invokeExact(scene): Unit
    standing = now
    isChanging = false
  }

  /** By the mixer, which waits for nobody: false if the scene is being changed. After true comes [[leave]]. */
  def enter(): Boolean = {
    isLookedInto = true
    if (isChanging) isLookedInto = false
    isLookedInto
  }

  def leave(): Unit = isLookedInto = false

  /** after the last look and the last run */
  def close(): Unit = making.withLock {
    isClosed = true
    applyChanges()
    for (mesh <- standing) release(mesh, mesh.handle.nn)
    standing = Array.empty
    context.release(PhononLibrary.sceneRelease, scene)
  }

  private def release(mesh: StandingMesh, handle: MemorySegment): Unit = {
    context.release(PhononLibrary.meshRelease, handle)
    mesh.handle = null
  }

  private def create(mesh: AcousticMesh, place: Placement): MemorySegment = {
    val own = Arena.ofConfined()
    try {
      val count = mesh.triangles
      val vertices = own.allocate(JAVA_FLOAT, 9L * count)
      val triangles = own.allocate(JAVA_INT, 3L * count)
      val materialOf = own.allocate(JAVA_INT, count.toLong)
      val materials = own.allocate(material, mesh.parts.size.toLong)
      var at = 0
      def writeVertex(point: Pga3dPoint): Unit = {
        val placed = place(point)
        vertices.setAtIndex(JAVA_FLOAT, 3L * at, placed.x.toFloat)
        vertices.setAtIndex(JAVA_FLOAT, 3L * at + 1, placed.y.toFloat)
        vertices.setAtIndex(JAVA_FLOAT, 3L * at + 2, placed.z.toFloat)
        triangles.setAtIndex(JAVA_INT, at.toLong, at)
        at += 1
      }
      for ((part, i) <- mesh.parts.zipWithIndex) {
        writeMaterial(part.material, materials.asSlice(i * material.byteSize, material.byteSize))
        part.triangles.foreach { triangle =>
          materialOf.setAtIndex(JAVA_INT, at / 3L, i)
          writeVertex(triangle.a)
          writeVertex(triangle.b)
          writeVertex(triangle.c)
        }
      }

      val settings = own.allocate(staticMeshSettings)
      settings.set(JAVA_INT, staticMeshSettings.offset("numVertices"), 3 * count)
      settings.set(JAVA_INT, staticMeshSettings.offset("numTriangles"), count)
      settings.set(JAVA_INT, staticMeshSettings.offset("numMaterials"), mesh.parts.size)
      settings.set(ADDRESS, staticMeshSettings.offset("vertices"), vertices)
      settings.set(ADDRESS, staticMeshSettings.offset("triangles"), triangles)
      settings.set(ADDRESS, staticMeshSettings.offset("materialIndices"), materialOf)
      settings.set(ADDRESS, staticMeshSettings.offset("materials"), materials)
      PhononContext.create(own, "mesh", target => PhononLibrary.meshCreate.invokeExact(scene, settings, target): Int)
    } finally own.close()
  }

  private def writeMaterial(from: AcousticMaterial, to: MemorySegment): Unit = {
    def bands(numbers: AcousticBands, at: Long): Unit = {
      to.set(JAVA_FLOAT, at, numbers.low.toFloat)
      to.set(JAVA_FLOAT, at + 4, numbers.middle.toFloat)
      to.set(JAVA_FLOAT, at + 8, numbers.high.toFloat)
    }
    bands(from.absorption, material.offset("absorption"))
    to.set(JAVA_FLOAT, material.offset("scattering"), from.scattering.toFloat)
    bands(from.transmission, material.offset("transmission"))
  }
}
