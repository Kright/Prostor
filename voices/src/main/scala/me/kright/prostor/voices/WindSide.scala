package me.kright.prostor.voices

import me.kright.prostor.sound.{NoiseBand, Silencer, SoundBlock}

/** The wind at one ear. */
private[voices] final class WindSide(sound: WindSound, seed: Long) {
  private val buffeting = new NoiseBand(hertz = 60, octaves = 2, seed)
  /** the eddies behind a windscreen are large: without it their hiss would drown the rush */
  private val large = new Silencer(200)
  private val rush = new NoiseBand(sound.hertz, octaves = 2.5, seed + 100)
  private val hiss = new NoiseBand(hertz = 2500, octaves = 2, seed + 200)
  private val calm = new Silencer(sound.silencer)
  /** it swells and falls within a second or two */
  private val gusts = new NoiseBand(hertz = 0.7, octaves = 1.5, seed + 300)

  /** @param from pascals, by the mean square, and `to` as the block ends
   * @param speed m/s */
  def render(pascals: Array[Float], from: Double, to: Double, speed: Double): Unit = {
    rush.tune(sound.hertz + 6 * speed, octaves = 2.5)
    val hissing = sound.hiss * WindSide.hissAt(speed)
    var i = 0
    while (i < SoundBlock.frames) {
      val swell = Math.max(0.4, 1 + sound.gusts * gusts.next())
      val noise = sound.buffeting * swell * large.next(buffeting.next()) + WindSide.rush * rush.next() + hissing * swell * hiss.next()
      pascals(i) = ((from + (to - from) * i / SoundBlock.frames) * swell * calm.next(noise)).toFloat
      i += 1
    }
  }
}


private[voices] object WindSide {
  /** the share of the rush, by which the others are told */
  inline val rush = 0.75

  /** of the hiss, if it is 1, by m/s */
  def hissAt(speed: Double): Double = 0.1 + 0.25 * Math.min(1, speed / 60)
}
