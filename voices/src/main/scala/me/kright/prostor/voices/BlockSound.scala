package me.kright.prostor.voices

import scala.collection.immutable.ArraySeq

/** The engine itself, without what goes through its pipes: valves that close, and fuel that burns with a knock.
 *
 * @param levelDb  a metre away, with the engine at its limit under full load
 * @param valves   how strongly two of them for each cylinder clatter
 * @param knock    of each firing on the walls: 0 for petrol, 1 for a diesel, which knocks with no load as well
 * @param rings    the tones of the walls that are knocked
 * @param silencer hertz: the lid of the bonnet */
final case class BlockSound(levelDb: Double = 64, valves: Double = 1, valvesHertz: Double = 3600, valvesOctaves: Double = 1.5,
                            knock: Double = 0, rings: ArraySeq[RingSound] = BlockSound.walls, silencer: Double = 5000) derives CanEqual, SoundNumbers {
  require(levelDb <= 160 && valves >= 0 && valves <= 100 && knock >= 0 && knock <= 100 && silencer >= 50 && silencer <= 1e6, s"up to 160 dB, shares of 0 to 100, a silencer from 50 Hz on, not $levelDb, $valves, $knock, $silencer")
  require(valvesHertz >= 10 && valvesHertz <= 16_000 && valvesOctaves >= 0.05 && valvesOctaves <= 6, s"valves of 10 to 16 000 Hz and 0.05 to 6 octaves, not $valvesHertz and $valvesOctaves")
}


object BlockSound {
  val walls: ArraySeq[RingSound] = ArraySeq(RingSound(420, 0.5, 0.6), RingSound(900, 0.4), RingSound(1700, 0.4, 0.8), RingSound(2900, 0.5, 0.5))
  /** not heard, and nothing is computed */
  val none: BlockSound = BlockSound(levelDb = Double.NegativeInfinity)
}
