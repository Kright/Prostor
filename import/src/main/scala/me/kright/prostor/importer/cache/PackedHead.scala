package me.kright.prostor.importer.cache

import scala.collection.immutable.ArraySeq

/** All of a [[PackedModel]] but what is large.
 *
 * @param key    what was asked for, see [[ModelCache]]
 * @param nodes  each before its children
 * @param texels metres that a texel of each image takes where the model draws it the largest; infinite for one that is always read whole
 * @param pieces of the streams, in the order of the file: a beginning of it has all meshes at about one error */
final case class PackedHead(key: String, sources: ArraySeq[SourceFile], notes: ArraySeq[String], nodes: ArraySeq[PackedNode], meshes: ArraySeq[PackedMesh],
                            images: ArraySeq[PackedImage], texels: ArraySeq[Double], materials: PackedMaterials, pieces: ArraySeq[PackedPiece]) derives PackedCodec {
  require(texels.size == images.size, s"${texels.size} sizes of texels for ${images.size} images")
}
