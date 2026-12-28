package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dMotor

/** A world that is mixed block by block by who tests it, on one thread and with no device.
 *
 * @param isRecorded else a [[SoundSpace]] is told that it plays, while blocks go as fast as they are made */
final class MixerByHand(sound: SoundWorld, isRecorded: Boolean = true) {
  private val (tables, mixer) = sound.attach(isRecorded = true)
  mixer.listener.isRecorded = isRecorded
  private val out = new Array[Float](2 * SoundBlock.frames)
  private var blocks = 0

  /** a frame of so many blocks; 0 for `dt` is a pause */
  def frame(head: Pga3dMotor, blocks: Int): Unit = {
    tables.recorded = this.blocks * SoundBlock.seconds
    sound.next(blocks * SoundBlock.seconds, head)
    var i = 0
    while (i < blocks) {
      this.blocks += 1
      mixer.mix(this.blocks * SoundBlock.seconds, out)
      i += 1
    }
  }

  /** of the last block */
  def isFinite: Boolean = out.forall(_.isFinite)
}
