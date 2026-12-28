package me.kright.prostor.sound

import me.kright.gametools.pga3d.*

/** Sounds and heads for the suites. */
object Tones {
  /** at the origin, looks along +z */
  val still: Pga3dMotor = Pga3dMotor.id

  /** to the right by so many radians: where was ahead is to the left after a quarter */
  def turned(angle: Double): Pga3dMotor = {
    val (from, to) = (Pga3dVector(0, 0, 1), Pga3dVector(-Math.sin(angle / 2), 0, Math.cos(angle / 2)))
    val half = Pga3dRotor.rotation(from, to)
    half.geometric(half).toMotor
  }

  def tone(hertz: Double, seconds: Double = 1): SoundClip = SoundClip.of(seconds)(t => 0.5 * Math.sin(2 * Math.PI * hertz * t))

  /** how far a wave bends at most between three samples, over what a tone of its peak and that frequency does: 1 for a clean one */
  def roughness(samples: Array[Float], hertz: Double, from: Double = 0, to: Double = Double.MaxValue): Double = {
    val first = Math.max(1, (from * SoundBlock.rate).toInt)
    val end = Math.min(samples.length - 1.0, to * SoundBlock.rate).toInt
    val peak = Iterator.range(first, end).map(i => Math.abs(samples(i))).max
    val bend = Iterator.range(first, end).map(i => Math.abs(samples(i - 1).toDouble - 2 * samples(i) + samples(i + 1))).max
    bend / (peak * Math.pow(2 * Math.PI * hertz / SoundBlock.rate, 2))
  }
}
