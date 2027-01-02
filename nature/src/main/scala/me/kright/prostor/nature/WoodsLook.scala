package me.kright.prostor.nature

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.nature.PlantKind.*

import scala.collection.immutable.ArraySeq

/** What grows on a land. How much of the ground it covers is said by the `cover` of the [[Land]].
 *
 * @param kinds   each with its share; where some gather others are fewer
 * @param spacing metres between trees where the cover is 1
 * @param end     metres from the eye to which trees are drawn, beyond it the ground has their colour; low plants to a seventh of it
 * @param seed    another wood of the same
 * @param shareAt times the share of a kind at a place. Trees make up for each other there, and none stand only where each of them has 0; low plants are fewer or more
 * @param tallAt  times the size of a kind at a place, 0.25 to 2: height, crown and trunk
 * @param detail  each version of a plant is shown to so many times its distance: 2 for finer woods, while all else in the scene stays as it is */
final case class WoodsLook(kinds: ArraySeq[(PlantKind, Double)] = WoodsLook.mixed, spacing: Double = 6.5, end: Double = 5000, seed: Int = 5,
                           shareAt: KindByPlace = KindByPlace.needlesAbove, tallAt: KindByPlace = KindByPlace.one, detail: Double = 1) derives CanEqual {
  require(kinds.forall(_._2 > 0), "the share of a kind of plant is above 0")
  require(kinds.map(_._1.name).distinct.size == kinds.size, s"two kinds of plants have one name: ${kinds.map(_._1.name).mkString(", ")}")
  require(spacing >= 2 && end >= 10 * spacing, s"trees $spacing m apart to $end m: 2 m at least, and ten times that")
  require(detail > 0 && detail < Double.PositiveInfinity, s"the detail of woods is above 0, not $detail")

  /** whether the ground has to be told of the kinds of each place, and not of the mean of them */
  private[nature] def isByPlace: Boolean = (shareAt ne KindByPlace.needlesAbove) || (tallAt ne KindByPlace.one)
}


object WoodsLook {
  val mixed: ArraySeq[(PlantKind, Double)] = ArraySeq(spruce -> 3.0, pine -> 1.5, oak -> 2.0, birch -> 2.0, dead -> 0.12, bush -> 1.5)

  val none: WoodsLook = WoodsLook(kinds = ArraySeq.empty)

  /** The woods of a mountain: broad leaves below, spruces above, lower towards the top, pines where it is steep, and what grows in light, as birches do, by the water and at the upper edge.
   *
   * @param foot  the height where the mountain begins, metres
   * @param top   the height where its woods end, `woodsTo` of the [[GroundLimits]]
   * @param water its height */
  def belts(foot: Double, top: Double, water: Double = Double.NegativeInfinity): WoodsLook = {
    require(foot < top, s"woods from $foot m up to $top m")

    // borders go up and down by a tenth of the way
    def high(x: Double, z: Double, at: LandPoint): Double = (at.height - foot) / (top - foot) + 0.1 * Noise.value(x / 210, z / 210)

    WoodsLook(shareAt = (kind, x, z, at) => if (kind.isLow) 1 else {
      val share = high(x, z, at)
      val steep = smoothStep(0.94, 0.86, at.normalY)
      val dry = smoothStep(2.5, 7, at.height - water)
      kind.habit match {
        case PlantHabit.Spruce => dry * smoothStep(0.35, 0.60, share)
        case PlantHabit.Pine => dry * (0.05 + 1.5 * steep)
        case PlantHabit.Broadleaf if kind.shade < 0.9 => 0.1 + 2 * (1 - dry) + 0.6 * smoothStep(0.75, 0.95, share)
        case PlantHabit.Broadleaf => dry * smoothStep(0.60, 0.35, share)
        case _ => 1
      }
    }, tallAt = (kind, x, z, at) => if (kind.isLow) 1 else 1.15 - 0.6 * smoothStep(0.45, 1, high(x, z, at)))
  }
}
