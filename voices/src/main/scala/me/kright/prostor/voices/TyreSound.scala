package me.kright.prostor.voices

import scala.collection.immutable.ArraySeq

/** How a tyre sounds. It squeals where it slips, rubs where it slips fast, and hums as it rolls.
 *
 * Its slip is whatever a game counts, metres a second or shares of the slip of its best grip: all goes by `slipFull`.
 *
 * @param squealDb    a metre away outside of the car, as `rubDb` and `rollDb`: who sits in it hears some 16 dB less, [[CarSources.follow]]. At `slipFull` under the load of a car that stands
 * @param squealHertz its tone; no two tyres of a car have the same, or they beat
 * @param slipFrom    where the squeal begins, and `slipFull`, where it is all there. By three times that its tone is a sixteenth higher, and from there to five times a part of it goes over into rubbing
 * @param spread      of its bundle of three tones, a share: the rasp
 * @param overtones   strong ones make a horn of it
 * @param rubDb       at twice `slipFull`; this and `rollDb` before the silencer, which takes some 2 dB of them
 * @param rollDb      at 14 m/s, 50 km/h, on asphalt: 9 dB more for twice the speed
 * @param humHertz    of the tread, and `humOctaves`; `silencer`: rubber that is as large as the waves of 1 kHz is dull above them
 * @param rings       what knocks of a road ring in: the tread, the air in the tyre */
final case class TyreSound(squealDb: Double = 106.3, squealHertz: Double = 1300, slipFrom: Double = 1, slipFull: Double = 4, spread: Double = 0.15, overtones: Double = 0.18,
                           rubDb: Double = 92, rollDb: Double = 86, humHertz: Double = 800, humOctaves: Double = 2.2, silencer: Double = 2500,
                           rings: ArraySeq[RingSound] = ArraySeq(RingSound(85, 1.2, 2.5), RingSound(215, 0.7, 2.5))) derives CanEqual, SoundNumbers {
  require(squealDb <= 160 && rubDb <= 160 && rollDb <= 160 && squealHertz >= 20 && squealHertz <= 8000, s"up to 160 dB and a squeal of 20 to 8000 Hz, not $squealDb, $rubDb, $rollDb, $squealHertz")
  require(slipFrom >= 0 && slipFull > slipFrom && slipFull <= 1000 && spread >= 0 && spread <= 1 && overtones >= 0 && overtones <= 2, s"a slip that is full after it began, a spread of 0 to 1, overtones of 0 to 2, not $slipFrom, $slipFull, $spread, $overtones")
  require(humHertz >= 10 && humHertz <= 16_000 && humOctaves >= 0.05 && humOctaves <= 6 && silencer >= 50 && silencer <= 1e6, s"a hum of 10 to 16 000 Hz and 0.05 to 6 octaves, a silencer from 50 Hz on, not $humHertz, $humOctaves, $silencer")

  /** the most it reaches a metre away, for its source */
  def mostDb: Double = Math.max(Math.max(squealDb + 3.5, rubDb + 9), rollDb + 25)
}
