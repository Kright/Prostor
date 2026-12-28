package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundBlock

/** Numbers that are told once a frame with their change a second, as they are at the end of each block: without a step where a frame corrects what had been reckoned on. */
private[mixing] final class Motion(size: Int) {
  val now: Array[Double] = new Array[Double](size)
  private val error = new Array[Double](size)

  /** @param values  and after them their change a second
   * @param offset  where they begin
   * @param seconds since they were true */
  def jump(values: Array[Double], offset: Int, seconds: Double): Unit = {
    var i = 0
    while (i < size) {
      error(i) = 0
      now(i) = values(offset + i) + values(offset + size + i) * seconds
      i += 1
    }
  }

  /** @param isNew the values or the clock are other than for the block before */
  def advance(values: Array[Double], offset: Int, seconds: Double, isNew: Boolean): Unit = {
    var i = 0
    while (i < size) {
      val change = values(offset + size + i)
      val told = values(offset + i) + change * seconds
      if (isNew) error(i) = now(i) + change * SoundBlock.seconds - told
      error(i) *= Motion.kept
      now(i) = told + error(i)
      i += 1
    }
  }
}


private[mixing] object Motion {
  /** a third is left after 30 ms */
  private val kept = Math.exp(-SoundBlock.seconds / 0.03)
}
