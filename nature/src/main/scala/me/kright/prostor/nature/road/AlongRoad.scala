package me.kright.prostor.nature.road

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.nature.Noise

/** What is told at places along a road is evened here: a value for each of `metres`; of a closed road the last one is the first again. */
private[nature] final class AlongRoad(metres: Array[Double], isClosed: Boolean) {
  private val count = metres.length - 1
  private val length = metres(count)

  /** the mean from `near` metres before each place to as many after it */
  def mean(values: Array[Double], near: Double): Array[Double] = {
    val sums = new Array[Double](count + 1)
    for (i <- 0 until count) sums(i + 1) = sums(i) + (metres(i + 1) - metres(i)) * (values(i) + values(i + 1)) / 2

    def sum(along: Double): Double = {
      if (isClosed) {
        val rounds = Math.floor(along / length)
        rounds * sums(count) + inside(along - rounds * length)
      }
      else if (along <= 0) along * values(0)
      else if (along >= length) sums(count) + (along - length) * values(count)
      else inside(along)
    }

    def inside(along: Double): Double = {
      val found = java.util.Arrays.binarySearch(metres, along)
      val i = Math.clamp(if (found < 0) -found - 2 else found, 0, count - 1)
      val gone = along - metres(i)
      val value = Noise.mix(values(i), values(i + 1), gone / (metres(i + 1) - metres(i)))
      sums(i) + gone * (values(i) + value) / 2
    }

    Array.tabulate(count + 1)(i => (sum(metres(i) + near) - sum(metres(i) - near)) / (2 * near))
  }

  /** The highest value near by, less `falling` for each metre to there. */
  def around(values: Array[Double], falling: Double): Array[Double] = {
    val highest = values.clone()
    for (_ <- 0 until (if (isClosed) 2 else 1)) {
      for (i <- 1 to count) highest(i) = Math.max(highest(i), highest(i - 1) - falling * (metres(i) - metres(i - 1)))
      for (i <- count - 1 to 0 by -1) highest(i) = Math.max(highest(i), highest(i + 1) - falling * (metres(i + 1) - metres(i)))
      if (isClosed) {
        highest(0) = Math.max(highest(0), highest(count))
        highest(count) = highest(0)
      }
    }
    highest
  }

  /** What is `fixed` at some places is so there, and the values beside it go over into it `within` metres.
   *
   * @param fixed not a number where nothing is */
  def joined(values: Array[Double], fixed: Array[Double], within: Double): Array[Double] = {
    val (before, sinceBefore) = nearestFixed(fixed, step = 1)
    val (after, tillAfter) = nearestFixed(fixed, step = -1)

    /** how much of what is missing at a fixed place is given so far from it */
    def share(far: Double, i: Int): Double = 1 - smoothStep(0, Math.min(within, sinceBefore(i) + tillAfter(i)), far)

    Array.tabulate(count + 1) { i =>
      if (!fixed(i).isNaN) fixed(i) else {
        var value = values(i)
        if (before(i) >= 0) value += (fixed(before(i)) - values(before(i))) * share(sinceBefore(i), i)
        if (after(i) >= 0) value += (fixed(after(i)) - values(after(i))) * share(tillAfter(i), i)
        value
      }
    }
  }

  /** the number of the fixed place that lies before each one, -1 for none, and the metres from it */
  private def nearestFixed(fixed: Array[Double], step: Int): (Array[Int], Array[Double]) = {
    val numbers = Array.fill(count + 1)(-1)
    val far = Array.fill(count + 1)(Double.PositiveInfinity)
    var i = if (step > 0) 0 else count
    // once more around a closed road: what lies before its first place is at its end
    for (_ <- 0 until (if (isClosed) 2 else 1); _ <- 0 to count) {
      val last = i - step
      if (!fixed(i).isNaN) {
        numbers(i) = i
        far(i) = 0
      } else if (last >= 0 && last <= count) {
        numbers(i) = numbers(last)
        far(i) = far(last) + Math.abs(metres(i) - metres(last))
      } else if (isClosed) {
        val other = if (step > 0) count else 0
        numbers(i) = numbers(other)
        far(i) = far(other)
      }
      i = if (i + step >= 0 && i + step <= count) i + step else if (step > 0) 0 else count
    }
    (numbers, far)
  }
}
