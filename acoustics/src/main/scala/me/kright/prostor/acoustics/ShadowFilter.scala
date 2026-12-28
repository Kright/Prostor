package me.kright.prostor.acoustics

import me.kright.prostor.sound.SoundBlock
import me.kright.prostor.sound.mixing.Samples

/** Makes a sound as quiet in each of its bands as what stands before it wants, by and by. Where nothing does it touches nothing. */
private[acoustics] final class ShadowFilter {
  /** as the last block ended */
  var low, middle, high = 1.0
  private var toLow, toMiddle, toHigh = 1.0
  /** what the two filters remember */
  private var belowLow, belowHigh = 0f

  def isOpen: Boolean = low == 1 && middle == 1 && high == 1 && toLow == 1 && toMiddle == 1 && toHigh == 1

  def aim(low: Double, middle: Double, high: Double): Unit = {
    toLow = low
    toMiddle = middle
    toHigh = high
  }

  /** for a sound that begins */
  def arrive(): Unit = {
    low = toLow
    middle = toMiddle
    high = toHigh
    belowLow = 0
    belowHigh = 0
  }

  def process(samples: Array[Float]): Unit = {
    if (isOpen) {
      belowLow = 0
      belowHigh = 0
      return
    }
    val fromLow = low
    val fromMiddle = middle
    val fromHigh = high
    low = ShadowFilter.next(low, toLow)
    middle = ShadowFilter.next(middle, toMiddle)
    high = ShadowFilter.next(high, toHigh)
    // what is low has the first, what is not the second, and what is high the third
    var one = (fromLow - fromMiddle).toFloat
    var two = (fromMiddle - fromHigh).toFloat
    var three = fromHigh.toFloat
    val oneStep = ((low - middle - (fromLow - fromMiddle)) / samples.length).toFloat
    val twoStep = ((middle - high - (fromMiddle - fromHigh)) / samples.length).toFloat
    val threeStep = ((high - fromHigh) / samples.length).toFloat
    var i = 0
    while (i < samples.length) {
      one += oneStep
      two += twoStep
      three += threeStep
      val sample = samples(i)
      val toLowStep = (sample - belowLow) * ShadowFilter.lowCorner
      val lows = belowLow + toLowStep
      belowLow = lows + toLowStep
      val toHighStep = (sample - belowHigh) * ShadowFilter.highCorner
      val upToHigh = belowHigh + toHighStep
      belowHigh = upToHigh + toHighStep
      samples(i) = one * lows + two * upToHigh + three * sample
      i += 1
    }
    belowLow = Samples.orSilence(belowLow)
    belowHigh = Samples.orSilence(belowHigh)
  }
}


private[acoustics] object ShadowFilter {
  /** the corners of the bands of Steam Audio */
  private val lowCorner = corner(800)
  private val highCorner = corner(8000)
  /** what is left of a change after a block: 50 ms to a third */
  private val kept = Math.exp(-SoundBlock.seconds / 0.05)

  private def corner(hertz: Double): Float = {
    val turn = Math.tan(Math.PI * hertz / SoundBlock.rate)
    (turn / (1 + turn)).toFloat
  }

  private def next(now: Double, to: Double): Double = if (Math.abs(now - to) < 1e-3) to else to + (now - to) * kept
}
