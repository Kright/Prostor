package me.kright.prostor.nature.grass

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** The same square of upright pictures of tufts. */
private[nature] object GrassCards {
  /** in a square metre */
  private inline val cards = 20.0
  /** metres across one, near the eye */
  inline val metres = 0.6
  /** for [[GrassThinning]] in place of the width of a blade */
  inline val wide = 0.020
  /** texels of one of the two pictures */
  private inline val side = 256
  val shares: ArraySeq[Double] = ArraySeq(0.5, 0.2, 0.07)

  def apply(density: Double)(using Arena): Mesh = {
    val sown = Sown.of(Math.max((cards * density * GrassSquares.side * GrassSquares.side).toInt, 1), tufts = 0, seed = 9)
    val counts = (1.0 +: shares).map(share => Math.max((sown.size * share).toInt, 1))
    val to = new GrassStreams(4 * counts.sum, 6 * counts.sum)
    for (count <- counts) {
      for (i <- 0 until count) {
        val picture = i % 2
        def corner(u: Int, v: Int): Int = to.vertex(sown(i), 0.5 * (picture + u), 1 - v, last = u.toDouble)

        val (a, b, c, d) = (corner(0, 0), corner(1, 0), corner(1, 1), corner(0, 1))
        to.triangle(a, b, c)
        to.triangle(a, c, d)
      }
      to.endVersion()
    }
    to.mesh("tufts")
  }

  /** two tufts beside each other, grey, a half on average */
  def picture(using Arena): Texture = {
    val lights = Array.fill(2 * side * side)(0.5)
    val alphas = new Array[Double](2 * side * side)
    val random = new Random(4)
    for (picture <- 0 until 2; _ <- 0 until 46) {
      val foot = side * (picture + random.between(0.14, 0.86))
      val (tall, bend, wide, light) = (side * random.between(0.4, 0.97), side * random.between(-0.2, 0.2), random.between(2.6, 4.6), random.between(0.3, 0.7))
      for (y <- 0 until tall.toInt) {
        val along = y / tall
        val middle = foot + bend * along * along
        val half = wide * (1 - along * along)
        for (x <- (middle - half - 1).toInt to (middle + half + 1).toInt if x >= picture * side + 1 && x < (picture + 1) * side - 1) {
          val share = Math.clamp(half - Math.abs(x + 0.5 - middle) + 0.5, 0.0, 1.0)
          val at = (side - 1 - y) * 2 * side + x
          lights(at) += (light - lights(at)) * share
          alphas(at) += (1 - alphas(at)) * share
        }
      }
    }
    val image = RawImage("tufts", 2 * side, side) { (x, y) =>
      val at = y * 2 * side + x
      val light = (255 * SrgbCurve.fromLinear(lights(at))).round.toInt
      (255 * alphas(at)).round.toInt << 24 | light << 16 | light << 8 | light
    }
    new Texture(image, Wrap.Clamp, Wrap.Clamp, smooth = true)
  }
}
