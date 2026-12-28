package me.kright.prostor.sound

/** Decibels, and what they are of. */
object SoundLevel {
  /** the pressure, by its mean square, of a level over 20 µPa: 94 dB are 1 Pa */
  def pascals(levelDb: Double): Double = 20e-6 * gain(levelDb)

  /** 2 for 6 dB */
  def gain(db: Double): Double = Math.pow(10, db / 20)

  /** the reverse of [[gain]] */
  def db(gain: Double): Double = 20 * Math.log10(gain)
}
