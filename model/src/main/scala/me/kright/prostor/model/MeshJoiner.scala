package me.kright.prostor.model

import me.kright.gametools.mathutil.FastRange

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/** What [[Mesh.joined]] and [[Mesh.ofVersions]] make: the vertices of all, one after another. */
private[model] final class MeshJoiner(name: String, meshes: ArraySeq[Mesh])(using Arena) {
  require(meshes.nonEmpty, s"mesh '$name' is joined of nothing")
  for (mesh <- meshes) require((mesh.bones == null) == (meshes(0).bones == null), s"mesh '$name': one of ${meshes(0)} and $mesh has bones and the other has none")

  private val firstVertices = meshes.scanLeft(0)((sum, mesh) => Math.addExact(sum, mesh.positions.size))
  private val firstIndices = meshes.scanLeft(0)((sum, mesh) => Math.addExact(sum, mesh.lods(0).indexCount))

  /** all of them at once */
  def mesh: Mesh = withLods(ArraySeq(MeshLod(0, firstIndices.last, error = 0)))

  /** one of them at a time */
  def versions(errors: ArraySeq[Double]): Mesh =
    withLods(meshes.indices.map(i => MeshLod(firstIndices(i), meshes(i).lods(0).indexCount, errors(i))).to(ArraySeq))

  private def withLods(lods: ArraySeq[MeshLod]): Mesh = new Mesh(name,
    positions = new PositionStream(joined(PositionStream.stride)(_.positions.memory)),
    surface = new SurfaceStream(joined(SurfaceStream.stride)(_.surface.memory)),
    hasTangents = meshes.forall(_.hasTangents),
    colors = colors,
    indices = indices,
    lods = lods,
    bones = if (meshes(0).bones != null) new BoneStream(joined(BoneStream.stride)(_.bones.nn.memory)) else null)

  private def joined(stride: Int)(streamOf: Mesh => MemorySegment): MemorySegment = {
    val result = StreamMemory.allocate(firstVertices.last, stride)
    for (i <- meshes.indices) {
      val stream = streamOf(meshes(i))
      MemorySegment.copy(stream, 0, result, firstVertices(i).toLong * stride, stream.byteSize)
    }
    result
  }

  /** white where a mesh has none */
  private def colors: ColorStream | Null = if (meshes.forall(_.colors == null)) null else {
    val result = ColorStream.allocate(firstVertices.last)
    result.memory.fill(-1)
    for (i <- meshes.indices) {
      val stream = meshes(i).colors
      if (stream != null) MemorySegment.copy(stream.memory, 0, result.memory, firstVertices(i).toLong * ColorStream.stride, stream.memory.byteSize)
    }
    result
  }

  private def indices: IndexStream = {
    val result = IndexStream.allocate(firstIndices.last, firstVertices.last)
    for (i <- meshes.indices) {
      val lod = meshes(i).lods(0)
      for (k <- FastRange(lod.indexCount)) result(firstIndices(i) + k) = firstVertices(i) + meshes(i).indices(lod.firstIndex + k)
    }
    result
  }
}
