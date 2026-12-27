package me.kright.prostor.importer.cache

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.WideIndices
import me.kright.prostor.model.{IndexStream, Mesh, MeshLod}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A copy of the indices of all versions of a mesh, one version after another, wherever they lie in the mesh. */
final class PackedVersions(mesh: Mesh)(using Arena) {
  val lods: ArraySeq[MeshLod] = {
    val firsts = mesh.lods.scanLeft(0)((sum, lod) => Math.addExact(sum, lod.indexCount))
    mesh.lods.zip(firsts).map((lod, first) => lod.copy(firstIndex = first))
  }

  val indices: IndexStream = WideIndices.allocate(lods.last.firstIndex + lods.last.indexCount)

  for ((from, to) <- mesh.lods.zip(lods); i <- FastRange(from.indexCount)) {
    indices(to.firstIndex + i) = mesh.indices(from.firstIndex + i)
  }
}
