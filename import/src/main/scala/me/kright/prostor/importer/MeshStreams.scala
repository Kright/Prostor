package me.kright.prostor.importer

import me.kright.prostor.importer.cache.PackedMesh
import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/** The memory of a mesh in pieces, one for each version: the vertices that no coarser version has, its own indices and its own meshlets.
 *
 * @param firstLod the finest version there is memory for
 * @param meshlets of the versions that there is memory for, with ranges of the indices of the whole mesh; null if it is not cut */
final class MeshStreams(val head: PackedMesh, firstLod: Int, positions: PositionStream, surface: SurfaceStream, colors: ColorStream | Null, indices: IndexStream,
                        meshlets: Meshlets | Null = null) {
  private def firstIndex: Int = head.lods(firstLod).firstIndex

  /** in the order of a file */
  def piece(lod: Int): ArraySeq[MemorySegment] = {
    val (from, to) = (head.firstVertexOf(lod), head.vertexCounts(lod))
    val range = head.lods(lod)

    def part(memory: MemorySegment, stride: Int, first: Int, count: Int): MemorySegment = memory.asSlice(first.toLong * stride, count.toLong * stride)

    val ofVertices = ArraySeq(
      part(positions.memory, PositionStream.stride, from, to - from),
      part(surface.memory, SurfaceStream.stride, from, to - from))
    val ofColors = if (colors == null) ArraySeq.empty[MemorySegment] else ArraySeq(part(colors.memory, ColorStream.stride, from, to - from))
    val ofMeshlets = if (meshlets == null) ArraySeq.empty[MemorySegment]
    else ArraySeq(part(meshlets.pieces.memory, MeshletStream.stride, meshlets.first(lod - firstLod), meshlets.count(lod - firstLod)))
    (ofVertices ++ ofColors :+ part(indices.memory, IndexStream.stride(indices.wide), range.firstIndex - firstIndex, range.indexCount)) ++ ofMeshlets
  }

  /** When all pieces are there. An index that is wild, or of a vertex that a finer version alone has, is refused here, before anybody has the mesh. */
  def toMesh(using Arena): Mesh = {
    val lods = head.lods.drop(firstLod).map(lod => lod.copy(firstIndex = lod.firstIndex - firstIndex))
    val cut = if (meshlets == null || firstIndex == 0) meshlets else ShiftedMeshlets.shifted(meshlets, by = -firstIndex)
    val mesh = new Mesh(head.name, positions, surface, head.hasTangents, colors, indices, lods, head.missingBefore(firstLod), meshlets = cut)
    require(mesh.box == head.box && mesh.sphere == head.sphere, s"$mesh is not of the size that its head tells")
    mesh
  }
}

object MeshStreams {
  /** @param scale   as in [[PackedMesh]]
   *  @param isWhole the same */
  def of(mesh: Mesh, scale: Double = 1, isWhole: Boolean = false): MeshStreams = {
    require(mesh.bones == null, s"$mesh has bones, and no file of a prepared model keeps them: no reader gives any")
    new MeshStreams(PackedMesh(mesh, scale, isWhole), firstLod = 0, mesh.positions, mesh.surface, mesh.colors, mesh.indices, mesh.meshlets)
  }

  /** to be filled
   *
   * @param meshletCounts of all versions, empty for a mesh that is not cut */
  def allocate(head: PackedMesh, firstLod: Int, meshletCounts: ArraySeq[Int])(using Arena): MeshStreams = {
    val vertexCount = head.vertexCounts(firstLod)
    new MeshStreams(head, firstLod,
      PositionStream.allocate(vertexCount),
      SurfaceStream.allocate(vertexCount),
      if (head.hasColors) ColorStream.allocate(vertexCount) else null,
      new IndexStream(StreamMemory.allocate(head.indexCountFrom(firstLod), IndexStream.stride(head.hasWideIndices)), head.hasWideIndices),
      if (meshletCounts.isEmpty) null else allocateMeshlets(meshletCounts.drop(firstLod)))
  }

  private def allocateMeshlets(counts: ArraySeq[Int])(using Arena): Meshlets = {
    val firsts = counts.scanLeft(0)(Math.addExact(_, _))
    new Meshlets(MeshletStream.allocate(firsts.last), firsts)
  }
}
