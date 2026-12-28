package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.StateFilter

/** For a [[SoundVoice]]: a pipe, a hollow, a sheet of metal that rings. A tone of its own goes through as loud as it is, others the quieter the farther, by 6 dB an octave.
 *
 * @param octaves how wide: 0.1 rings on after a knock, 1 only colours */
final class Resonator(hertz: Double, octaves: Double) {
  private val filter = new StateFilter
  tune(hertz, octaves)

  /** once a block for a tone that glides, or at each sample; it goes on ringing */
  def tune(hertz: Double, octaves: Double): Unit = filter.bandPass(StateFilter.warped(hertz), octaves)

  /** a sample goes in, one comes out */
  def next(in: Double): Double = filter.next(in)
}
