package me.kright.prostor.voices

import scala.collection.immutable.ArraySeq

/** What an engine shakes: the floor and the walls of a car, a low rumble for who sits in it.
 *
 * @param levelDb   a metre away, with the engine at its limit under full load; it is no softer at lower revolutions
 * @param strengths of the blows of the cylinders, in the order of [[EngineSound.firings]], and round again if there are fewer: unlike ones rumble, alike ones hum
 * @param rings     the tones of the body
 * @param silencer  hertz: what is above it is not felt
 * @param closed    what is left of it with no load, 0 to 1 */
final case class BodySound(levelDb: Double = 68, strengths: ArraySeq[Double] = ArraySeq(1.0, 0.7, 1.2, 0.85), rings: ArraySeq[RingSound] = BodySound.car, silencer: Double = 120, closed: Double = 0.35) derives CanEqual, SoundNumbers {
  require(levelDb <= 160 && silencer >= 50 && silencer <= 1e6 && closed >= 0 && closed <= 1, s"up to 160 dB, a silencer from 50 Hz on, a share of 0 to 1 that is left with no load, not $levelDb, $silencer, $closed")
  require(strengths.nonEmpty && strengths.forall(strength => strength >= 0 && strength <= 10), s"a strength of 0 to 10 at least, not $strengths")
}


object BodySound {
  val car: ArraySeq[RingSound] = ArraySeq(RingSound(36, 1.0, 0.7), RingSound(68, 1.0), RingSound(110, 0.9, 0.6))
  /** not heard, and nothing is computed */
  val none: BodySound = BodySound(levelDb = Double.NegativeInfinity)
}
