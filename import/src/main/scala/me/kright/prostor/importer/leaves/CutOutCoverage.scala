package me.kright.prostor.importer.leaves

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.{MipChain, Pixels}

import scala.collection.immutable.ArraySeq

/**
 * Keeps holes and leaves of their size in the distance: the alpha of each mip is scaled until as large a share of it is there as of level 0.
 *
 * The share is that of the picture, where a sampler mixes neighbour texels: a leaf of one texel is a peak, and less than a texel of it is seen.
 */
final class CutOutCoverage(val threshold: Double) {
  require(threshold.isFinite, s"the threshold of a cut-out is $threshold")

  /** in sixteenths of a byte, as the samples are */
  private val leastThere = Math.ceil(threshold * 255 * 16 - 1e-6)

  /** by four samples in each texel */
  def share(level: Pixels): Double = share(level, scale = 1)

  /** @return the first [[CutOutCoverage.levelCount]] of them */
  def keep(levels: ArraySeq[Pixels]): ArraySeq[Pixels] = {
    val kept = levels.take(CutOutCoverage.levelCount(levels(0).width, levels(0).height))
    if (leastThere > 0) {
      val wanted = share(kept(0))
      kept.tail.foreach(level => scaleAlpha(level, scaleFor(level, wanted)))
    }
    kept
  }

  /** 1 if the share is right already: no other scale is better for such a level, and most of the texels are in such ones */
  private def scaleFor(level: Pixels, wanted: Double): Double = {
    var best = 1.0
    var bestShare = share(level)
    val grows = bestShare < wanted
    var near = 1.0
    var far = if (grows) CutOutCoverage.largestScale else 1 / CutOutCoverage.largestScale
    var steps = 0
    while (steps < 12 && Math.abs(bestShare - wanted) > 0.001) {
      val middle = Math.sqrt(near * far)
      val middleShare = share(level, middle)
      if (Math.abs(middleShare - wanted) < Math.abs(bestShare - wanted)) {
        best = middle
        bestShare = middleShare
      }
      if ((middleShare < wanted) == grows) near = middle else far = middle
      steps += 1
    }
    best
  }

  private def scaleAlpha(level: Pixels, scale: Double): Unit =
    if (scale != 1) {
      val alphas = scaledAlphas(scale)
      val row = new Array[Int](level.width)
      for (y <- FastRange(level.height)) {
        level.readRow(y, row)
        for (x <- FastRange(row.length)) {
          row(x) = row(x) & 0xFFFFFF | alphas(Pixels.alpha(row(x))) << 24
        }
        level.writeRow(y, row)
      }
    }

  private def share(level: Pixels, scale: Double): Double = {
    val alphas = scaledAlphas(scale)
    val texels = new Array[Int](level.width)

    def read(y: Int, row: Array[Int]): Unit = {
      level.readRow(Math.clamp(y, 0, level.height - 1), texels)
      for (x <- FastRange(row.length)) row(x) = alphas(Pixels.alpha(texels(x)))
    }

    var above, row, below = new Array[Int](level.width)
    read(0, above)
    read(0, row)
    var there = 0L
    for (y <- FastRange(level.height)) {
      read(y + 1, below)
      there += samplesThere(row, above) + samplesThere(row, below)
      val free = above
      above = row
      row = below
      below = free
    }
    there / (4.0 * level.width * level.height)
  }

  /** of two samples a texel, a quarter of a texel off its centre, to the left and to the right, both towards the row `beside` */
  private def samplesThere(row: Array[Int], beside: Array[Int]): Int = {
    var result = 0
    var center = 3 * row(0) + beside(0)
    var left = center
    for (x <- FastRange(row.length)) {
      val next = Math.min(x + 1, row.length - 1)
      val right = 3 * row(next) + beside(next)
      if (3 * center + left >= leastThere) result += 1
      if (3 * center + right >= leastThere) result += 1
      left = center
      center = right
    }
    result
  }

  private def scaledAlphas(scale: Double): Array[Int] =
    Array.tabulate(256)(alpha => Math.min(Math.round(alpha * scale), 255).toInt)
}

object CutOutCoverage {
  private inline val largestScale = 64.0

  /** down to 8 texels a side: in a smaller level all of the picture is there or none of it, whatever the scale */
  def levelCount(width: Int, height: Int): Int = Math.max(MipChain.levelCount(1, Math.min(width, height)) - 3, 1)
}
