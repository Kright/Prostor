package me.kright.prostor.acoustics

import me.kright.prostor.sound.mixing.Samples

/** What was told now and then, on its way there block by block.
 *
 * @param share of the way that is left, a block */
private[acoustics] final class GlidingNumbers(count: Int, share: Double) {
  val now: Array[Double] = new Array[Double](count)
  private var isNew = true

  /** at once if nothing was told before */
  def follow(told: Array[Double]): Unit = {
    val part = if (isNew) 1.0 else share
    var i = 0
    while (i < count) {
      now(i) = Samples.orSilence(now(i) + (told(i) - now(i)) * part)
      i += 1
    }
    isNew = false
  }

  /** what comes next has nothing to do with what was */
  def forget(): Unit = isNew = true
}
