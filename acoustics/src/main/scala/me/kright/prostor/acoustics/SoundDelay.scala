package me.kright.prostor.acoustics

import me.kright.prostor.sound.SoundBlock

/** Remembers the last samples, block by block. First [[write]], or [[read]] with a delay of a block at least. */
private[acoustics] final class SoundDelay(longest: Int) {
  private val ring = new Array[Float](Integer.highestOneBit(longest + SoundBlock.frames - 1) * 2)
  /** where the next block goes: rings are a power of two and blocks another, so none is torn */
  private var next = 0

  def write(block: Array[Float]): Unit = {
    System.arraycopy(block, 0, ring, next, SoundBlock.frames)
    next = (next + SoundBlock.frames) & (ring.length - 1)
  }

  /** @param delay samples before the block that was written last */
  def read(delay: Int, into: Array[Float]): Unit = copy(next - SoundBlock.frames - delay, into)

  /** @param delay samples before the block that comes, one block of them at least */
  def readAhead(delay: Int, into: Array[Float]): Unit = copy(next - delay, into)

  private def copy(from: Int, into: Array[Float]): Unit = {
    val first = from & (ring.length - 1)
    val whole = Math.min(SoundBlock.frames, ring.length - first)
    System.arraycopy(ring, first, into, 0, whole)
    System.arraycopy(ring, 0, into, whole, SoundBlock.frames - whole)
  }

  def clear(): Unit = java.util.Arrays.fill(ring, 0f)
}
