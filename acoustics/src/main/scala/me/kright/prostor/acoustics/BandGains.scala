package me.kright.prostor.acoustics

import me.kright.prostor.sound.SoundBlock
import me.kright.prostor.sound.mixing.Samples

/** Multiplies three bands, parted at 800 and 8000 Hz as in the responses of the library: what lies between two of them gets something of both. */
private[acoustics] final class BandGains {
  /** as the last block ended */
  private var low, middle, high = 0f
  private var underLow, underMiddle = 0f

  def isOpen: Boolean = low != 0 || middle != 0 || high != 0

  /** to other gains within the block, and the result is added to `sum` */
  def addTo(sum: Array[Float], samples: Array[Float], toLow: Double, toMiddle: Double, toHigh: Double): Unit = {
    // of what is under 800, under 8000 and of all
    var (first, second, third) = (low - middle, middle - high, high)
    val firstStep = ((toLow - toMiddle).toFloat - first) / SoundBlock.frames
    val secondStep = ((toMiddle - toHigh).toFloat - second) / SoundBlock.frames
    val thirdStep = (toHigh.toFloat - third) / SoundBlock.frames
    var (under, over) = (underLow, underMiddle)
    var i = 0
    while (i < SoundBlock.frames) {
      first += firstStep
      second += secondStep
      third += thirdStep
      val sample = samples(i)
      under += (sample - under) * BandGains.lowShare
      over += (sample - over) * BandGains.middleShare
      sum(i) += first * under + second * over + third * sample
      i += 1
    }
    underLow = Samples.orSilence(under)
    underMiddle = Samples.orSilence(over)
    low = toLow.toFloat
    middle = toMiddle.toFloat
    high = toHigh.toFloat
  }

  def clear(): Unit = {
    underLow = 0
    underMiddle = 0
    low = 0
    middle = 0
    high = 0
  }
}


private object BandGains {
  private def share(hertz: Double): Float = (1 - Math.exp(-2 * Math.PI * hertz / SoundBlock.rate)).toFloat

  private val lowShare = share(800)
  private val middleShare = share(8000)
}
