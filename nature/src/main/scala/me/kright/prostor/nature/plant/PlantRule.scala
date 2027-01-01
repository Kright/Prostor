package me.kright.prostor.nature.plant

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.nature.scatter.{ScatterRule, Thinning}
import me.kright.prostor.nature.{KindByPlace, LandPoint, Noise, PlantKind, WoodsLook}

import scala.collection.immutable.ArraySeq

/** Trees by the cover of a land, with gaps where the sun comes to the ground, or low plants at the edges of it. Kinds keep together in groups of some hundred metres. */
private[nature] final class PlantRule(look: WoodsLook, isLow: Boolean) extends ScatterRule {
  import PlantRule.*

  val kinds: ArraySeq[PlantKind] = look.kinds.map(_._1).filter(_.isLow == isLow)
  private val shares = look.kinds.filter(_._1.isLow == isLow).map(_._2).toArray
  private val ofAll = shares.sum / look.kinds.map(_._2).sum
  private val seed = look.seed

  /** by kinds, [[shapes]] of each */
  override def modelAt(x: Double, z: Double, point: LandPoint, luck: Double, choice: Double): Int = {
    val cover = point.cover
    if (cover <= 0) return -1
    val chance = if (isLow) Math.min(ofAll * asked(x, z, point) * (6 * cover * (1 - cover) + 0.6 * cover), 0.9) else cover * smoothStep(-0.7, -0.3, Noise.value(x / 26 + seed, z / 26))
    if (luck >= chance) return -1

    var sum = 0.0
    var last = -1
    var i = 0
    while (i < shares.length) {
      val own = weight(i, x, z, point)
      if (own > 0) last = i
      sum += own
      i += 1
    }
    if (last < 0) return -1
    var left = choice * sum
    i = 0
    while (i < last && left >= weight(i, x, z, point)) {
      left -= weight(i, x, z, point)
      i += 1
    }
    // any digits that the choice of the kind did not use
    shapes * i + (choice * 8191 % 1 * shapes).toInt
  }

  override val isMarked: Boolean = look.tallAt ne KindByPlace.one

  override def scaleAt(model: Int, x: Double, z: Double, point: LandPoint, scale: Double): Double =
    if (isMarked) Thinning.marked(scale * tall(model / shapes, x, z, point), Thinning.classOf(scale)) else scale

  /** how much there is of a kind, beside the others */
  def weight(kind: Int, x: Double, z: Double, point: LandPoint): Double =
    shares(kind) * Math.exp(2.6 * Noise.value(x / 190 + 37.7 * kind + seed, z / 190 - 11.3 * kind)) * shareOf(kind, x, z, point)

  def tall(kind: Int, x: Double, z: Double, point: LandPoint): Double = Math.clamp(look.tallAt(kinds(kind), x, z, point), lowest, tallest)

  private def shareOf(kind: Int, x: Double, z: Double, point: LandPoint): Double = Math.max(look.shareAt(kinds(kind), x, z, point), 0)

  /** times all of them that the look has */
  private def asked(x: Double, z: Double, point: LandPoint): Double = {
    var sum, all = 0.0
    var i = 0
    while (i < shares.length) {
      sum += shares(i) * shareOf(i, x, z, point)
      all += shares(i)
      i += 1
    }
    sum / all
  }
}


private[nature] object PlantRule {
  /** plants of one kind that differ; more are seen to be the same less, and take 5 MB of the card each */
  inline val shapes = 2
  /** times the size of a kind */
  inline val lowest = 0.25
  inline val tallest = 2.0
}
