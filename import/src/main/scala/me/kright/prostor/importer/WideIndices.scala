package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.{IndexStream, Mesh, StreamMemory}

import java.lang.foreign.Arena

/** Indices of 32 bits, whatever the number of vertices: native tools take no others. */
object WideIndices {
  def allocate(count: Int)(using Arena): IndexStream =
    IndexStream(StreamMemory.allocate(count, IndexStream.stride(wide = true)), wide = true)

  /** a copy */
  def of(mesh: Mesh, lod: Int)(using Arena): IndexStream = {
    val range = mesh.lods(lod)
    val result = allocate(range.indexCount)
    for (i <- FastRange(range.indexCount)) {
      result(i) = mesh.indices(range.firstIndex + i)
    }
    result
  }

  /** the same memory */
  def part(indices: IndexStream, first: Int, count: Int): IndexStream = {
    val stride = IndexStream.stride(indices.wide)
    IndexStream(indices.memory.asSlice(first.toLong * stride, count.toLong * stride), indices.wide)
  }
}
