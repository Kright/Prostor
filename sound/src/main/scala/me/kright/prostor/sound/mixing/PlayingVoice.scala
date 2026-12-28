package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{SoundBlock, SoundSource, SoundVoice}

import scala.collection.mutable.ArrayBuffer

/** A voice of a world with all sources that sound by it, for the loop. The mixer uses `voice` and `block` while it has a slot. */
private[sound] final class PlayingVoice(val voice: SoundVoice, val owner: PlacedSounds) {
  /** what the voice writes, of its own length */
  val row: Array[Double] = new Array[Double](voice.controls)
  /** made when it is heard for the first time */
  var block: SoundBlock | Null = null
  val sources = new ArrayBuffer[SoundSource](1)
  var slot = -1
  /** samples it has sounded, heard or not; less than 0 before the first frame in which time goes */
  var age = -1.0
  /** squared, at the ears, by all of its sources */
  var power = 0.0
  /** the frame in which it was chosen last */
  var chosenIn = 0L

  def isHeard: Boolean = slot >= 0
}
