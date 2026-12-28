package me.kright.prostor.nature.plant

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.nature.scatter.ScatterRule
import me.kright.prostor.nature.{LandPoint, Noise, PlantHabit, PlantKind}

import scala.collection.immutable.ArraySeq

/** Trees by the cover of a land, with gaps where the sun comes to the ground, or low plants at the edges of it. Kinds keep together in groups of some hundred metres.
 *
 * @param share of the low ones among all */
private[nature] final class PlantRule(kinds: ArraySeq[(PlantKind, Double)], isLow: Boolean, share: Double, seed: Int) extends ScatterRule {
  import PlantRule.*

  private val shares = kinds.map(_._2).toArray
  private val hasNeedles = kinds.map(kind => kind._1.habit == PlantHabit.Spruce || kind._1.habit == PlantHabit.Pine).toArray

  /** by kinds, [[shapes]] of each */
  override def modelAt(x: Double, z: Double, point: LandPoint, luck: Double, choice: Double): Int = {
    val cover = point.cover
    val chance = if (isLow) Math.min(share * (6 * cover * (1 - cover) + 0.6 * cover), 0.9) else cover * smoothStep(-0.7, -0.3, Noise.value(x / 26 + seed, z / 26))
    if (luck >= chance) return -1

    var sum = 0.0
    var i = 0
    while (i < shares.length) {
      sum += weight(i, x, z, point.height)
      i += 1
    }
    var left = choice * sum
    i = 0
    while (i < shares.length - 1 && left >= weight(i, x, z, point.height)) {
      left -= weight(i, x, z, point.height)
      i += 1
    }
    // any digits that the choice of the kind did not use
    shapes * i + (choice * 8191 % 1 * shapes).toInt
  }

  private def weight(kind: Int, x: Double, z: Double, height: Double): Double = {
    val high = Math.clamp(height / 250, 0.0, 1.0)
    shares(kind) * Math.exp(2.6 * Noise.value(x / 190 + 37.7 * kind + seed, z / 190 - 11.3 * kind)) * (if (hasNeedles(kind)) 0.6 + 1.6 * high else 1.3 - high)
  }
}


private[nature] object PlantRule {
  /** plants of one kind that differ; more are seen to be the same less, and take 5 MB of the card each */
  inline val shapes = 2
}
