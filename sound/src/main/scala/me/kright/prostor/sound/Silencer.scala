package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.StateFilter

/** For a [[SoundVoice]]: wool in a box, a lid, rubber. What is above `hertz` stays in it, 12 dB for an octave. A noise that has none hisses, for beyond its band a [[NoiseBand]] loses 6. */
final class Silencer(hertz: Double) {
  private val filter = new StateFilter
  tune(hertz)

  /** once a block for one that opens */
  def tune(hertz: Double): Unit = filter.lowPass(StateFilter.warped(hertz))

  /** a sample goes in, one comes out */
  def next(in: Double): Double = filter.next(in)
}
