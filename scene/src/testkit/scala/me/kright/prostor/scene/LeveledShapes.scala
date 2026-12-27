package me.kright.prostor.scene

import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/** meshes and images of which the coarse part alone may be there, as a prepared file gives it */
object LeveledShapes {
  /** from the coarsest one */
  private val rings = ArraySeq(4, 6, 12, 24)
  val lodCount: Int = rings.size

  /** A ball of radius 1 whose coarse versions have vertices of their own, before those of the finer ones. */
  def ball(color: LinearColor | Null = null)(using Arena): Mesh = {
    val balls = rings.map(count => TestShapes.sphere(rings = count, color = color))
    val firstVertices = balls.scanLeft(0)(_ + _.positions.size)
    val indexCounts = balls.map(_.indices.size).reverse
    val indices = IndexStream.allocate(indexCounts.sum, firstVertices.last)
    val lods = ArraySeq.tabulate(lodCount)(i => MeshLod(indexCounts.take(i).sum, indexCounts(i), error = if (i == 0) 0 else 1 - Math.cos(Math.PI / 2 / rings(lodCount - 1 - i))))
    for ((lod, i) <- lods.zipWithIndex; from = lodCount - 1 - i; k <- 0 until lod.indexCount) indices(lod.firstIndex + k) = firstVertices(from) + balls(from).indices(k)
    val colors = if (color == null) null else ColorStream(joined(balls.map(_.colors.nn.memory)))
    new Mesh("ball", PositionStream(joined(balls.map(_.positions.memory))), SurfaceStream(joined(balls.map(_.surface.memory))), hasTangents = true, colors, indices, lods)
  }

  /** the versions of `mesh` from `first` on, and the vertices that these have */
  def from(first: Int, mesh: Mesh): Mesh = if (first == 0) mesh else {
    val lods = mesh.lods.drop(first)
    val firstIndex = lods(0).firstIndex
    val stride = IndexStream.stride(mesh.indices.wide)
    val indices = new IndexStream(mesh.indices.memory.asSlice(firstIndex.toLong * stride), mesh.indices.wide)
    val vertices = (0 until indices.size).map(indices(_)).max + 1L
    val colors = mesh.colors
    new Mesh(mesh.name, PositionStream(mesh.positions.memory.asSlice(0, vertices * PositionStream.stride)), SurfaceStream(mesh.surface.memory.asSlice(0, vertices * SurfaceStream.stride)),
      mesh.hasTangents, if (colors == null) null else ColorStream(colors.memory.asSlice(0, vertices * ColorStream.stride)), indices,
      lods.map(lod => lod.copy(firstIndex = lod.firstIndex - firstIndex)), MissingVersions(mesh.lods.take(first).map(_.error), mesh.box, mesh.sphere, SeenArea.of(mesh)))
  }

  /** the levels of `image` from `first` on */
  def from(first: Int, image: TexelImage): TexelImage =
    new TexelImage(image.name, Math.max(image.width >> first, 1), Math.max(image.height >> first, 1), image.format, image.srgb, image.levels.drop(first), image.content)

  private def joined(parts: ArraySeq[MemorySegment])(using Arena): MemorySegment = {
    val result = StreamMemory.allocate(parts.map(_.byteSize.toInt).sum, stride = 1)
    var from = 0L
    for (part <- parts) {
      MemorySegment.copy(part, 0, result, from, part.byteSize)
      from += part.byteSize
    }
    result
  }
}
