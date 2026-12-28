package me.kright.prostor.nature

import me.kright.prostor.nature.PlantKind.*

import scala.collection.immutable.ArraySeq

/** What grows on a land. How much of the ground it covers is said by the `cover` of the [[Land]].
 *
 * @param kinds   each with its share; where some gather others are fewer, and higher up there are more of those with needles
 * @param spacing metres between trees where the cover is 1
 * @param end     metres from the eye to which trees are drawn; low plants to a seventh of it
 * @param seed    another wood of the same */
final case class WoodsLook(kinds: ArraySeq[(PlantKind, Double)] = WoodsLook.mixed, spacing: Double = 6.5, end: Double = 5000, seed: Int = 5) derives CanEqual {
  require(kinds.forall(_._2 > 0), "the share of a kind of plant is above 0")
  require(kinds.map(_._1.name).distinct.size == kinds.size, s"two kinds of plants have one name: ${kinds.map(_._1.name).mkString(", ")}")
  require(spacing >= 2 && end >= 10 * spacing, s"trees $spacing m apart to $end m: 2 m at least, and ten times that")
}


object WoodsLook {
  val mixed: ArraySeq[(PlantKind, Double)] = ArraySeq(spruce -> 3.0, pine -> 1.5, oak -> 2.0, birch -> 2.0, dead -> 0.12, bush -> 1.5)

  val none: WoodsLook = WoodsLook(kinds = ArraySeq.empty)
}
