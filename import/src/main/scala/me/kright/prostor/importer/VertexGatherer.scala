package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/** A new mesh out of the vertices of another, each with all it has. */
final class VertexGatherer(val source: Mesh, val vertexCount: Int)(using Arena) {
  val positions: PositionStream = PositionStream.allocate(vertexCount)
  val surface: SurfaceStream = SurfaceStream.allocate(vertexCount)
  val colors: ColorStream | Null = if (source.colors != null) ColorStream.allocate(vertexCount) else null
  val bones: BoneStream | Null = if (source.bones != null) BoneStream.allocate(vertexCount) else null

  def copy(from: Int, to: Int): Unit = {
    copy(source.positions.memory, positions.memory, from, to, PositionStream.stride)
    copy(source.surface.memory, surface.memory, from, to, SurfaceStream.stride)
    val sourceColors = source.colors
    if (sourceColors != null && colors != null) copy(sourceColors.memory, colors.memory, from, to, ColorStream.stride)
    val sourceBones = source.bones
    if (sourceBones != null && bones != null) copy(sourceBones.memory, bones.memory, from, to, BoneStream.stride)
  }

  /** @param table for each vertex of the source its new number, or -1 */
  def copyAll(table: IndexStream): Unit =
    for (vertex <- FastRange(table.size)) {
      if (table(vertex) >= 0) copy(from = vertex, to = table(vertex))
    }

  def toMesh(indices: IndexStream, lods: ArraySeq[MeshLod], hasTangents: Boolean = source.hasTangents, meshlets: Meshlets | Null = null): Mesh =
    new Mesh(source.name, positions, surface, hasTangents, colors, indices, lods, bones = bones, meshlets = meshlets)

  private def copy(source: MemorySegment, target: MemorySegment, from: Int, to: Int, stride: Int): Unit =
    MemorySegment.copy(source, from.toLong * stride, target, to.toLong * stride, stride)
}
