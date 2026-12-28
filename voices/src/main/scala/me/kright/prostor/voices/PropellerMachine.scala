package me.kright.prostor.voices

import me.kright.prostor.sound.*

private[voices] final class PropellerMachine(sound: PropellerSound, seed: Long, gain: Double) extends VoiceMachine[PropellerMachine] {
  private val blades = PulseTrain.even(sound.blades, seed + 22)
  private val swish = new NoiseBand(hertz = 900, octaves = 3, seed + 24)
  private val slowly = new NoiseBand(hertz = 2, octaves = 2, seed + 26)
  private val air = new Silencer(hertz = 3000)
  private var before = 0.0
  blades.rise = 0.35
  blades.unevenness = 0.02

  def goOnFrom(before: PropellerMachine): Unit = blades.goOnFrom(before.blades)

  def render(from: Array[Double], to: Array[Double], pascals: Array[Array[Float]]): Unit = {
    if (from(0) < 0.5 && to(0) < 0.5) return

    blades.width = width(to)
    val (slapFrom, slapTo) = (slap(from), slap(to))
    val (windFrom, windTo) = (wind(from), wind(to))
    var i = 0
    while (i < SoundBlock.frames) {
      val share = i.toDouble / SoundBlock.frames
      val hertz = (from(0) + (to(0) - from(0)) * share) * (1 + sound.wander * slowly.next())
      val blade = blades.next(hertz / SoundBlock.rate)
      val passes = (blade - before) * SoundBlock.rate / Math.max(hertz, 1)
      before = blade
      pascals(0)(i) = (gain * ((slapFrom + (slapTo - slapFrom) * share) * passes + air.next((windFrom + (windTo - windFrom) * share) * (0.6 + 0.8 * blade) * swish.next()))).toFloat
      i += 1
    }
  }

  /** of the speed of sound */
  private def tip(row: Array[Double]): Double = Math.min(0.95, row(0) * 2 * Math.PI * sound.radius / PropellerSound.speedOfSound)

  /** of a turn: a blade fills a part of the way to the next one */
  private def width(row: Array[Double]): Double = (0.08 + 0.30 * (1 - tip(row)) + 0.10 * (1 - row(2))) * 2 / Math.max(2, sound.blades.size)

  private def slap(row: Array[Double]): Double = Math.pow(tip(row) / 0.85, 5) * (0.3 + 0.7 * row(1)) * (0.35 + 0.65 * row(2)) * 0.65 * width(row)

  private def wind(row: Array[Double]): Double = PropellerMachine.ofNoise * sound.noise * Math.pow(tip(row) / 0.85, 3) * (0.5 + 0.5 * row(1))
}


private object PropellerMachine {
  /** 14 dB under the slap */
  private inline val ofNoise = 0.2
}
