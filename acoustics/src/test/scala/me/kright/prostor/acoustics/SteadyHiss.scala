package me.kright.prostor.acoustics

import me.kright.prostor.sound.{SoundBlock, SoundVoice}

/** white noise */
final class SteadyHiss extends SoundVoice(controls = 0) {
  private val random = new java.util.Random(1)

  def write(row: Array[Double]): Unit = ()

  def render(block: SoundBlock): Unit = for (i <- 0 until SoundBlock.frames) block.pascals(0)(i) = (0.2 * random.nextGaussian()).toFloat
}
