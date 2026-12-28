package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundLevel}

import scala.collection.immutable.ArraySeq

/** By how much the outputs of a machine are to be louder to have the levels that a value tells. */
private[voices] object VoiceLevels {
  /** blocks: until all rings, and so many as are measured */
  private inline val before = 8
  private inline val measured = 40

  /** @param machine whose outputs are as they come, for this alone
   * @param controls of the state in which it has the levels
   * @param levelsDb by output */
  def gains(machine: VoiceMachine[?], controls: Array[Double], levelsDb: ArraySeq[Double]): ArraySeq[Double] = {
    val pascals = Array.fill(levelsDb.size)(new Array[Float](SoundBlock.frames))
    val squares = new Array[Double](levelsDb.size)
    for (i <- 0 until before + measured) {
      for (samples <- pascals) java.util.Arrays.fill(samples, 0f)
      machine.render(controls, controls, pascals)
      if (i >= before) for (k <- squares.indices; sample <- pascals(k)) squares(k) += sample.toDouble * sample
    }
    ArraySeq.tabulate(levelsDb.size) { k =>
      val mean = Math.sqrt(squares(k) / (measured * SoundBlock.frames))
      if (mean == 0) 0 else SoundLevel.pascals(levelsDb(k)) / mean
    }
  }
}
