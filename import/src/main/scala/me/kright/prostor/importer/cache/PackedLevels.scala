package me.kright.prostor.importer.cache

import scala.collection.immutable.ArraySeq

/** How much of a [[PackedModel]] is read.
 *
 * @param lods   by the number of a mesh: the finest version
 * @param levels by the number of an image: the largest level */
final case class PackedLevels(lods: ArraySeq[Int], levels: ArraySeq[Int]) derives CanEqual
