package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.{MeshLod, MeshletStream, Meshlets}

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/** Copies of pieces whose indices lie elsewhere. */
private object ShiftedMeshlets {
  /** @param versions the pieces of each, with ranges counted from its own first index */
  def joined(versions: ArraySeq[MeshletStream], lods: ArraySeq[MeshLod])(using Arena): Meshlets = {
    val firsts = versions.scanLeft(0)(_ + _.size)
    val result = MeshletStream.allocate(firsts.last)
    for (i <- versions.indices) copy(versions(i), result, firsts(i), lods(i).firstIndex)
    new Meshlets(result, firsts)
  }

  def shifted(meshlets: Meshlets, by: Int)(using Arena): Meshlets = {
    val result = MeshletStream.allocate(meshlets.pieces.size)
    copy(meshlets.pieces, result, first = 0, by)
    new Meshlets(result, meshlets.firsts)
  }

  private def copy(from: MeshletStream, to: MeshletStream, first: Int, by: Int): Unit = {
    MemorySegment.copy(from.memory, 0, to.memory, first.toLong * MeshletStream.stride, from.memory.byteSize)
    for (i <- FastRange(from.size)) to.setRange(first + i, from.firstIndex(i) + by, from.indexCount(i))
  }
}
