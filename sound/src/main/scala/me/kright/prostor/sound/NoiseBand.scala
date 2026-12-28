package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.StateFilter

import java.util.SplittableRandom

/** For a [[SoundVoice]]: a hiss, a rush, a rumble. Its mean square is 1 whatever the band, so `SoundLevel.pascals(70) * noise.next()` has 70 dB.
 *
 * @param octaves how wide between the places where 3 dB are gone; beyond them 6 dB an octave
 * @param seed    the same noise for the same one, so two that sound at once have two */
final class NoiseBand(hertz: Double, octaves: Double, seed: Long) {
  private val random = new SplittableRandom(seed)
  private val filter = new StateFilter
  private var loudness = 0.0
  tune(hertz, octaves)

  /** once a block for a band that glides */
  def tune(hertz: Double, octaves: Double): Unit = {
    filter.bandPass(StateFilter.warped(hertz), octaves)
    // of numbers that lie evenly from -1 to 1 the mean square is a third
    loudness = Math.sqrt(3 / filter.shareOfNoise)
  }

  def next(): Double = loudness * filter.next(2 * random.nextDouble() - 1)
}
