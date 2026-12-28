package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.Directivity

/** What a [[Directivity]] leaves of a sound: lows and highs, each by a gain that goes evenly from block to block, so nothing steps however a thing turns. */
private[mixing] final class SideFilter {
  private var state = 0.0
  private var ofLow, ofHigh = 1.0
  private var toLow, toHigh = 1.0
  private var directivity = Directivity.none

  def reset(): Unit = {
    state = 0
    ofLow = toLow
    ofHigh = toHigh
  }

  /** @param behind 0 ahead of it, 1 right behind it */
  def aim(directivity: Directivity, behind: Double): Unit = {
    this.directivity = directivity
    toLow = if (directivity.lowDb == 0) 1 else Math.pow(10, directivity.lowDb * behind / 20)
    toHigh = if (directivity.highDb == 0) 1 else Math.pow(10, directivity.highDb * behind / 20)
  }

  /** all is as it came: there is nothing to do */
  def isOpen: Boolean = directivity.isNone && ofLow == 1 && ofHigh == 1

  /** @param around gets what goes to all sides, on the mean */
  def process(samples: Array[Float], around: Array[Float]): Unit = {
    val step = directivity.step
    val lowMore = (toLow - ofLow) / samples.length
    val highMore = (toHigh - ofHigh) / samples.length
    var i = 0
    while (i < samples.length) {
      val in = samples(i)
      val half = step * (in - state)
      val low = state + half
      state = low + half
      val high = in - low
      around(i) = (directivity.lowAround * low + directivity.highAround * high).toFloat
      samples(i) = ((ofLow + lowMore * (i + 1)) * low + (ofHigh + highMore * (i + 1)) * high).toFloat
      i += 1
    }
    ofLow = toLow
    ofHigh = toHigh
    state = Samples.orSilence(state)
  }
}
