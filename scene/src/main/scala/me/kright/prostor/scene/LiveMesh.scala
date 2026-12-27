package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.{SceneTables, UnsentChange}
import me.kright.prostor.vulkan.VulkanCommandList

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A mesh whose vertices the program writes while it is drawn: a tyre, a flag. Made by [[Scene.live]], closed by who has asked for it; its
 * node leaves the scene then.
 *
 * What is written into [[positions]], [[surface]] and [[colors]] is seen after [[Scene.update]]. The next `select` reads them, so between these two
 * nobody writes. */
final class LiveMesh private[scene](val node: SceneNode, tables: SceneTables, scope: CloseableScope) extends AutoCloseable {
  private val pooled = node.parts(0).mesh
  private val bounds = new VertexBounds
  private val change = new UnsentChange
  pooled.isLive = true

  private var isClosed = false
  /** for [[Scene.change]] */
  val material: SceneMaterial = node.parts(0).material

  /** Metres of the space of the node. Refused after the close, as [[surface]] is; one that is kept is written to nobody then. */
  def positions: PositionStream = open.positions

  /** normals, uv, and tangents where the material has a normal map */
  def surface: SurfaceStream = open.surface

  /** null for a mesh that was made without them */
  def colors: ColorStream | Null = open.colors

  override def toString: String = s"the live $node"

  private[scene] def update(): Unit = {
    bounds.find(positions, pooled.mesh)
    pooled.sphere = bounds.sphere
    change.mark()
  }

  /** In the list and not by an upload, for a list before this one may not have drawn yet. */
  private[scene] def send(list: VulkanCommandList): Unit = {
    if (change.isWaiting) {
      val geometry = tables.geometry
      list.copy(positions.memory, geometry.positions.complete(list), pooled.firstVertex)
      list.copy(surface.memory, geometry.surfaces.complete(list), pooled.firstVertex)
      val written = colors
      if (written != null) list.copyBytes(written.memory, geometry.indices.complete(list), GeometrySize.wordBytes.toLong * (pooled.firstVertex + pooled.colorShift))
      change.giveTo(list)
      pooled.vertexChanges += 1
    }
  }

  override def close(): Unit = {
    tables.writer("LiveMesh.close")(tables.live.remove(this))
    isClosed = true
    scope.close()
  }

  private def open: Mesh = {
    if (isClosed) throw new IllegalStateException(s"${node.name} is closed, its vertices are written no more")
    pooled.mesh
  }
}


private[scene] object LiveMesh {
  /** With vertices of its own and its first version alone: the errors of the others are those of the mesh at rest, and a flag at rest is flat. */
  def copyOf(mesh: Mesh)(using Arena): Mesh = {
    require(mesh.bones == null, s"$mesh has bones: it is loaded and bent, or live")
    val lod = mesh.lods(0)
    val colors = mesh.colors
    val indexBytes = IndexStream.stride(mesh.indices.wide).toLong
    new Mesh(mesh.name, new PositionStream(StreamMemory.copy(mesh.positions.memory)), new SurfaceStream(StreamMemory.copy(mesh.surface.memory)),
      mesh.hasTangents, if (colors == null) null else new ColorStream(StreamMemory.copy(colors.memory)),
      new IndexStream(mesh.indices.memory.asSlice(lod.firstIndex * indexBytes, lod.indexCount * indexBytes), mesh.indices.wide),
      ArraySeq(MeshLod(0, lod.indexCount, error = 0)))
  }
}
