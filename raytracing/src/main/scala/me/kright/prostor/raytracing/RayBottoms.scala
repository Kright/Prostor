package me.kright.prostor.raytracing

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.scene.{GeometryPool, PooledMesh}
import me.kright.prostor.scene.gpu.SceneBuffers
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import java.lang.foreign.{MemorySegment, ValueLayout}

/** The structures of versions of meshes that somebody has asked for: built by a budget, the coarse ones first, copied into as little memory as they
 * need, and freed when they are not asked for any more or their mesh leaves the pool. A frame is a submit.
 *
 * By the thread that selects from the scene, in lists that are submitted in this order. */
private[raytracing] final class RayBottoms(geometry: GeometryPool, builder: VulkanStructureBuilder)(using device: VulkanDevice) extends VulkanListWatcher, AutoCloseable {
  import RayBottoms.*

  private val scope = new CloseableScope
  /** of structures as they are built; those that were copied are gone soon, and their blocks too */
  private val young = scope.addOrCloseScope(new VulkanStructureMemory("rays/young"))
  private val copied = scope.addOrCloseScope(new VulkanStructureMemory("rays/copied"))
  private val sizes = scope.addOrCloseScope(new VulkanStructureSizes("rays/sizes", mostWaiting))
  private val freeSizes = new java.util.ArrayDeque[Integer]()
  for (i <- FastRange(mostWaiting)) freeSizes.add(i)

  /** by the number of a version */
  private var bottoms = new Array[RayBottom | Null](0)
  private var asks = new Array[Boolean](0)
  val table: RayTable = scope.addOrCloseScope(new RayTable)
  private val asked = new RayQueue

  /** by the last [[build]], those that were not there before */
  val lastBuilt = new java.util.ArrayList[RayBottom]()
  private val built = new java.util.ArrayList[RayBottom]()
  /** in lists that are not submitted */
  private val recorded = new java.util.ArrayList[RayBottom]()
  /** for the size of their copy, in the order of the building */
  private val waiting = new java.util.ArrayDeque[RayBottom]()
  private var changesSeen = 0L
  /** of the budget, since the last submit */
  private var spent = 0
  private var sumOfBytes = 0L

  /** of all structures, those that are built and not copied yet with all they take now */
  def bytes: Long = sumOfBytes

  def count: Int = built.size

  /** of the memory they lie in */
  def allocatedBytes: Long = young.allocatedBytes + copied.allocatedBytes

  /** asked for and not built yet */
  def pending: Int = asked.count

  /** of some version of it a structure is asked for and not built yet */
  def isAsked(mesh: PooledMesh): Boolean = {
    var isAny = false
    eachVersion(mesh, 0, mesh.lodCount - 1)(version => isAny ||= version < bottoms.length && asks(version) && bottoms(version) == null)
    isAny
  }

  /** the structure that things of this version are met by, null while there is none */
  def of(version: Int): RayBottom | Null = if (version < bottoms.length) bottoms(version) else null

  /** something wants this version, and there may be no structure of it; again does nothing */
  def ask(version: Int): Unit = if (version < bottoms.length && bottoms(version) == null && !asks(version)) {
    val mesh = geometry.meshOf(version)
    val wanted = if (mesh == null) -1 else mesh.lodOf(version)
    if (mesh != null && wanted >= 0) {
      val lod = Math.max(wanted, mesh.firstLod)
      eachVersion(mesh, firstOf(mesh, lod), lod)(asks(_) = true)
      val triangles = mesh.lod(lod).indexCount / 3
      if (triangles > 0) asked.add(mesh.firstVersion + lod, triangles)
    }
  }

  /** Builds and copies what this frame has a budget for; after it [[table]] is right in `list`.
   *
   * @param buffers of the scene in this list
   * @param budget  of a frame in triangles, of which a structure costs [[RayBottoms.trianglesOfOne]] more than it has; a mesh of more goes alone
   * @return whether meshes have come or gone since the last time: then all that waited is forgotten, and who still wants it asks again */
  def build(list: VulkanCommandList, buffers: SceneBuffers, budget: Int): Boolean = {
    lastBuilt.clear()
    fit(buffers.versions.count)
    val changes = geometry.changes
    val hasChanged = changes != changesSeen
    if (hasChanged) {
      changesSeen = changes
      dropLost()
    }
    copyDone(list)
    refitMoved(list, buffers)
    if (asked.count > 0) buildAsked(list, buffers, budget)
    table.send(list)
    hasChanged
  }

  /** [[table]] in a list that builds nothing */
  def send(list: VulkanCommandList, buffers: SceneBuffers): Unit = {
    fit(buffers.versions.count)
    table.send(list)
  }

  /** @param stamps when each version was asked for last, by its number
   *  @param since  those asked for at this time or later stay */
  def forget(stamps: MemorySegment, since: Int): Unit = {
    def isOld(version: Int): Boolean = version * 4L < stamps.byteSize && stamps.getAtIndex(ValueLayout.JAVA_INT, version) < since

    FastRange.cfor(built.size - 1, _ >= 0, _ - 1) { i =>
      val bottom = built.get(i)
      var isLeft = true
      eachVersion(bottom)(version => isLeft &= isOld(version))
      if (isLeft) drop(bottom)
    }
  }

  override def submitted(list: VulkanCommandList): Unit = {
    spent = 0
    FastRange.cfor(recorded.size - 1, _ >= 0, _ - 1) { i =>
      val bottom = recorded.get(i)
      if (bottom.recordedBy eq list) {
        recorded.remove(i)
        bottom.recordedBy = null
        val before = bottom.copiedFrom
        if (before == null) bottom.builtWith = list.ticket
        else {
          bottom.copiedFrom = null
          freeSizes.addLast(bottom.sizePlace)
          close(before)
        }
      }
    }
  }

  override def givenUp(list: VulkanCommandList): Unit = {
    spent = 0
    // what it has refitted is refitted again: nobody notes in which list that was
    for (i <- FastRange(built.size)) built.get(i).vertexChanges = -1
    FastRange.cfor(recorded.size - 1, _ >= 0, _ - 1) { i =>
      val bottom = recorded.get(i)
      if (bottom.recordedBy eq list) {
        val before = bottom.copiedFrom
        if (before == null) {
          drop(bottom)
          ask(bottom.firstVersion)
        } else {
          recorded.remove(i)
          bottom.recordedBy = null
          bottom.copiedFrom = null
          close(bottom.structure)
          bottom.structure = before
          waiting.addFirst(bottom)
          show(bottom)
        }
      }
    }
  }

  override def close(): Unit = {
    FastRange.cfor(built.size - 1, _ >= 0, _ - 1)(i => drop(built.get(i)))
    scope.close()
  }

  private def fit(versions: Int): Unit = if (versions > bottoms.length) {
    bottoms = java.util.Arrays.copyOf(bottoms.asInstanceOf[Array[AnyRef]], versions).asInstanceOf[Array[RayBottom | Null]]
    asks = java.util.Arrays.copyOf(asks, versions)
    table.fit(versions)
  }

  /** The meshes of some have left, and others may have their numbers by now; or their version is there no more, or versions that they stood for are. */
  private def dropLost(): Unit = {
    FastRange.cfor(built.size - 1, _ >= 0, _ - 1) { i =>
      val bottom = built.get(i)
      if ((geometry.meshOf(bottom.firstVersion) ne bottom.mesh) || bottom.lod < bottom.mesh.firstLod) drop(bottom)
    }
    for (i <- FastRange(built.size)) {
      val bottom = built.get(i)
      val first = firstOf(bottom.mesh, bottom.lod)
      if (first != bottom.firstLod) {
        mark(bottom, isThere = false)
        setAddress(bottom, GpuUntypedAddress(0L))
        bottom.firstLod = first
        show(bottom)
      }
    }
    java.util.Arrays.fill(asks, false)
    asked.clear()
    for (i <- FastRange(built.size)) mark(built.get(i), isThere = true)
  }

  private def copyDone(list: VulkanCommandList): Unit = {
    var isOpen = false
    var bottom = waiting.peekFirst()
    while (bottom != null && bottom.recordedBy == null && bottom.builtWith.isAwaited) {
      waiting.removeFirst()
      val bytes = sizes(bottom.sizePlace)
      if (bytes < bottom.structure.bytes) {
        if (!isOpen) {
          list.watch(this)
          list.beginBuild("rays/copies", builder)
          isOpen = true
        }
        val smaller = VulkanStructure.ofCopy("rays/bottom", copied, bytes)
        builder.copySmaller(bottom.structure, smaller)
        bottom.copiedFrom = bottom.structure
        bottom.structure = smaller
        sumOfBytes += bytes
        record(bottom, list)
        show(bottom)
      } else freeSizes.addLast(bottom.sizePlace)
      bottom = waiting.peekFirst()
    }
    if (isOpen) list.endBuild(builder)
  }

  /** All of them, whatever the budget: a structure of the pose of before is wrong, and a refit is cheap. */
  private def refitMoved(list: VulkanCommandList, buffers: SceneBuffers): Unit = {
    var isOpen = false
    for (i <- FastRange(built.size)) {
      val bottom = built.get(i)
      if (bottom.mesh.mayChange && bottom.vertexChanges != bottom.mesh.vertexChanges) {
        if (!isOpen) {
          list.watch(this)
          list.reads(buffers.positions).beginBuild("rays/refits", builder)
          isOpen = true
        }
        builder.refit(bottom.structure, buffers.positions, bottom.mesh.firstVertex, bottom.mesh.vertexCount, indicesOf(bottom.mesh, bottom.lod, buffers))
        bottom.vertexChanges = bottom.mesh.vertexChanges
      }
    }
    if (isOpen) list.endBuild(builder)
  }

  private def indicesOf(mesh: PooledMesh, lod: Int, buffers: SceneBuffers): VulkanIndexSlice = {
    val range = mesh.lod(lod)
    buffers.indices.slice(mesh.firstIndex + range.firstIndex, range.indexCount, if (mesh.mesh.indices.wide) VulkanIndexType.UInt32 else VulkanIndexType.UInt16)
  }

  private def buildAsked(list: VulkanCommandList, buffers: SceneBuffers, budget: Int): Unit = {
    asked.sort()
    if (freeSizes.isEmpty || !isWithin(budget, asked.triangles(0))) return

    list.watch(this)
    val firstOfList = recorded.size
    var taken = 0
    list.reads(buffers.positions).build("rays/bottoms", builder) { build =>
      while (taken < asked.count && !freeSizes.isEmpty && isWithin(budget, asked.triangles(taken))) {
        val triangles = asked.triangles(taken)
        spent += triangles + trianglesOfOne
        make(build, list, buffers, version = asked.version(taken), triangles)
        taken += 1
      }
    }
    list.build("rays/sizes", builder) { build =>
      FastRange.cfor(firstOfList, _ < recorded.size, _ + 1) { i =>
        val bottom = recorded.get(i)
        if (bottom.isCopied) build.askSmaller(bottom.structure, sizes, bottom.sizePlace)
      }
    }
    asked.removeFirst(taken)
  }

  private def isWithin(budget: Int, triangles: Int): Boolean = spent == 0 || spent.toLong + triangles + trianglesOfOne <= budget

  private def make(build: VulkanStructureBuilder, list: VulkanCommandList, buffers: SceneBuffers, version: Int, triangles: Int): Unit = {
    val pooled = geometry.meshOf(version).nn
    val lod = pooled.lodOf(version)
    val indexType = if (pooled.mesh.indices.wide) VulkanIndexType.UInt32 else VulkanIndexType.UInt16
    val moves = pooled.mayChange
    val structure = VulkanStructure.ofTriangles("rays/bottom", if (moves) copied else young, triangles, pooled.vertexCount, indexType, moves)
    val bottom = new RayBottom(pooled, lod, structure, if (moves) -1 else freeSizes.removeFirst())
    bottom.vertexChanges = pooled.vertexChanges
    bottom.firstLod = firstOf(pooled, lod)
    build.triangles(structure, buffers.positions, pooled.firstVertex, pooled.vertexCount, indicesOf(pooled, lod, buffers))
    built.add(bottom)
    lastBuilt.add(bottom)
    if (bottom.isCopied) waiting.addLast(bottom)
    sumOfBytes += structure.bytes
    record(bottom, list)
    mark(bottom, isThere = true)
    show(bottom)
  }

  private def record(bottom: RayBottom, list: VulkanCommandList): Unit = {
    bottom.recordedBy = list
    recorded.add(bottom)
  }

  private def drop(bottom: RayBottom): Unit = {
    built.remove(bottom)
    recorded.remove(bottom)
    val before = bottom.copiedFrom
    if (waiting.remove(bottom) || before != null) freeSizes.addLast(bottom.sizePlace)
    mark(bottom, isThere = false)
    setAddress(bottom, GpuUntypedAddress(0L))
    close(bottom.structure)
    if (before != null) close(before)
  }

  private def close(structure: VulkanStructure): Unit = {
    sumOfBytes -= structure.bytes
    structure.close()
  }

  private def mark(bottom: RayBottom, isThere: Boolean): Unit = {
    val value = if (isThere) bottom else null
    eachVersion(bottom) { version =>
      bottoms(version) = value
      asks(version) = isThere
    }
  }

  /** the finest version that this one is drawn for */
  private def firstOf(mesh: PooledMesh, lod: Int): Int = if (lod == mesh.firstLod) 0 else lod

  private inline def eachVersion(bottom: RayBottom)(inline body: Int => Unit): Unit = eachVersion(bottom.mesh, bottom.firstLod, bottom.lod)(body)

  /** in the chain of all lods and in those of their own */
  private inline def eachVersion(mesh: PooledMesh, firstLod: Int, lastLod: Int)(inline body: Int => Unit): Unit = {
    FastRange.cfor(firstLod, _ <= lastLod, _ + 1) { lod =>
      body(mesh.firstVersion + lod)
      body(mesh.chainOf(lod))
    }
  }

  private def show(bottom: RayBottom): Unit = setAddress(bottom, bottom.structure.address)

  private def setAddress(bottom: RayBottom, address: GpuUntypedAddress): Unit = eachVersion(bottom)(version => table(version) = address)
}


private[raytracing] object RayBottoms {
  /** A triangle takes the GPU 3.7 ns. A structure takes it 6 us, and the CPU 40, with its copy: it is code that runs seldom, 10 to 15 once HotSpot knows
   * it (RTX 4080). */
  inline val trianglesOfOne = 5000
  /** that are built and not copied: those of the lists in flight, by the budget 26 in each by default */
  private inline val mostWaiting = 512
}
