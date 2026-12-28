package me.kright.prostor.voices

import scala.collection.immutable.ArraySeq

/** The way of a gas out of an engine or into it, as it is heard at its end.
 *
 * @param levelDb   a metre away, with the engine at its limit under full load
 * @param strengths of the cylinders, in the order of [[EngineSound.firings]], and round again if there are fewer: alike they buzz, a fifth apart they growl
 * @param rings     the pipes and boxes it goes through; their tones stay as the engine turns faster
 * @param silencer  hertz: what is above it stays in the wool, 12 dB an octave
 * @param noise     of the gas, beside its pushes
 * @param closed    what a closed throttle leaves of both, 0 to 1; 1 for an engine without one
 * @param pipes     metres from each cylinder to where they meet, in the order of `strengths`: a longer one is heard later, at any revolutions by the same time. Only how they differ is heard */
final case class DuctSound(levelDb: Double, strengths: ArraySeq[Double], rings: ArraySeq[RingSound], silencer: Double, noise: Double, noiseHertz: Double, noiseOctaves: Double, closed: Double, pipes: ArraySeq[Double] = ArraySeq(0.0)) derives CanEqual, SoundNumbers {
  require(levelDb <= 160 && silencer >= 50 && silencer <= 1e6 && noise >= 0 && noise <= 100 && closed >= 0 && closed <= 1, s"up to 160 dB, a silencer from 50 Hz on, a noise of 0 to 100, a share of 0 to 1 that a closed throttle leaves, not $levelDb, $silencer, $noise, $closed")
  require(noiseHertz >= 10 && noiseHertz <= 16_000 && noiseOctaves >= 0.05 && noiseOctaves <= 6, s"a noise of 10 to 16 000 Hz and 0.05 to 6 octaves, not $noiseHertz and $noiseOctaves")
  require(strengths.nonEmpty && strengths.forall(strength => strength >= 0 && strength <= 10), s"a strength of 0 to 10 at least, not $strengths")
  require(pipes.nonEmpty && pipes.forall(metres => metres >= 0 && metres <= 10), s"a pipe of 0 to 10 m at least, not $pipes")
}


object DuctSound {
  val exhaust: DuctSound = DuctSound(
    levelDb = 99.3, strengths = ArraySeq(1.0, 0.8, 1.16, 0.93),
    rings = ArraySeq(RingSound(82, 1.1), RingSound(165, 0.9, 0.85), RingSound(330, 0.8, 0.75), RingSound(640, 0.8, 0.5), RingSound(1250, 1.1, 0.35), RingSound(2500, 1.2, 0.2)),
    silencer = 2200, noise = 0.8, noiseHertz = 1300, noiseOctaves = 2.5, closed = 0.3, pipes = ArraySeq(0.0, 0.0, 0.0, 0.0))
  /** the box of the air filter */
  val intake: DuctSound = DuctSound(
    levelDb = 93.6, strengths = ArraySeq(0.9, 1.15, 0.82, 1.1),
    rings = ArraySeq(RingSound(130, 1.0, 0.5), RingSound(260, 0.6), RingSound(500, 0.5, 0.9), RingSound(900, 0.7, 0.55), RingSound(1700, 1.0, 0.3)),
    silencer = 2000, noise = 0.5, noiseHertz = 2200, noiseOctaves = 2, closed = 0.2)
  /** not heard, and nothing is computed */
  val none: DuctSound = exhaust.copy(levelDb = Double.NegativeInfinity)
}
