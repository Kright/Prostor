package me.kright.prostor.importer

import me.kright.prostor.model.{BoneStream, ColorStream, IndexStream, PositionStream, SurfaceStream}

import java.lang.foreign.MemorySegment

/** `size` bytes of every vertex, `stride` bytes apart. */
final class VertexField(val memory: MemorySegment, val size: Int, val stride: Int) {
  def holds(vertexCount: Int): Boolean =
    vertexCount > 0 && memory.byteSize >= (vertexCount - 1L) * stride + size
}

object VertexField {
  def positions(stream: PositionStream): VertexField =
    VertexField(stream.memory, PositionStream.stride, PositionStream.stride)

  def colors(stream: ColorStream): VertexField =
    VertexField(stream.memory, ColorStream.stride, ColorStream.stride)

  def bones(stream: BoneStream): VertexField =
    VertexField(stream.memory, BoneStream.stride, BoneStream.stride)

  /** as packed */
  def normals(stream: SurfaceStream): VertexField =
    VertexField(stream.memory, size = 4, SurfaceStream.stride)

  /** as packed, with the sign */
  def tangents(stream: SurfaceStream): VertexField =
    VertexField(stream.memory.asSlice(4), size = 4, SurfaceStream.stride)

  def uvs(stream: SurfaceStream): VertexField =
    VertexField(stream.memory.asSlice(8), size = 8, SurfaceStream.stride)

  def indices(stream: IndexStream): VertexField = {
    val stride = IndexStream.stride(stream.wide)
    VertexField(stream.memory, stride, stride)
  }
}
