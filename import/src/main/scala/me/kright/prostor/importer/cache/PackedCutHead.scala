package me.kright.prostor.importer.cache

import scala.collection.immutable.ArraySeq

/** The head of a [[PackedModel]] some of whose meshes are cut.
 *
 * @param meshletCounts by the number of a mesh: how many pieces each version has; empty for one that is not cut */
final case class PackedCutHead(head: PackedHead, meshletCounts: ArraySeq[ArraySeq[Int]]) derives PackedCodec {
  require(meshletCounts.size == head.meshes.size, s"${meshletCounts.size} meshes with meshlets of ${head.meshes.size}")
  for ((counts, mesh) <- meshletCounts.zip(head.meshes)) {
    require(counts.isEmpty || (counts.size == mesh.lods.size && counts.forall(_ > 0)), s"mesh '${mesh.name}' has ${mesh.lods.size} lods with $counts meshlets")
  }
}
