package me.kright.prostor.voices

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.{SoundBlock, SoundVoice}

import scala.collection.immutable.ArraySeq

/** The air that rushes by a head, computed: output 0 at its left, 1 at its right. */
final class WindVoice(first: WindSound = WindSound(), seed: Long = 0) extends SoundVoice(controls = 1, outputs = 2) {
  /** m/s, of the air against the head */
  var speed = 0.0

  private var told = first
  private val change = new MachineChange(new WindMachine(first, seed), outputs)

  def sound: WindSound = told

  /** while it plays, too: heard after 21 ms and by a fade of 21 more */
  def sound_=(next: WindSound): Unit = if (next != told) {
    told = next
    change.asked = new WindMachine(next, seed)
  }

  def write(row: Array[Double]): Unit = row(0) = Told.within(speed, 0, 1000)

  def render(block: SoundBlock): Unit = change.render(block)
}


object WindVoice {
  /** both outputs, in the axes of the head */
  def places(levelDb: Double = 95): ArraySeq[VoicePlace] = ArraySeq(VoicePlace(0, Pga3dPoint(0.4, 0, 0.1), levelDb), VoicePlace(1, Pga3dPoint(-0.4, 0, 0.1), levelDb))
}
