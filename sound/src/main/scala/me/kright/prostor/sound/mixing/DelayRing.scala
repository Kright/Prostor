package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundBlock

/** What a source has sent out, and where it was then: the ears hear it later. Written by the mixer alone, block after block.
 *
 * @param size samples, a power of two */
private[prostor] final class DelayRing(val size: Int) {
  /** the beginning is there once more behind the end, for who reads a few at once */
  val samples: Array[Float] = new Array[Float](size + SincReader.taps)
  /** x, y, z as each block ended */
  val places: Array[Double] = new Array[Double](size / SoundBlock.frames * 3)

  /** for another source */
  def clear(): Unit = java.util.Arrays.fill(samples, 0f)

  /** @param at   samples since the source began, a whole number of blocks
   * @param from a factor as the block before ended
   * @param to   and as this one ends */
  def write(block: Array[Float], at: Long, from: Double, to: Double): Unit = {
    val first = (at & (size - 1)).toInt
    if (from == 1 && to == 1) System.arraycopy(block, 0, samples, first, block.length) else {
      val step = ((to - from) / block.length).toFloat
      var i = 0
      while (i < block.length) {
        samples(first + i) = block(i) * (from.toFloat + step * (i + 1))
        i += 1
      }
    }
    if (first == 0) System.arraycopy(samples, 0, samples, size, SincReader.taps)
  }
}


private[sound] object DelayRing {
  /** the longest way, and a little for what is read around it */
  def sizeFor(delay: Double): Int = Integer.highestOneBit(delay.toInt + 4 * SoundBlock.frames) * 2
}
