package me.kright.prostor.acoustics

import java.lang.invoke.VarHandle

/** Numbers that one thread writes and others read, all of one writing or none; nobody waits. */
private[acoustics] final class SharedNumbers(size: Int) {
  private val numbers = new Array[Double](size)
  /** odd while they are written */
  @volatile private var stamp = 0

  /** @param count so many of the first */
  def write(from: Array[Double], count: Int = size): Unit = {
    val before = stamp
    stamp = before + 1
    VarHandle.storeStoreFence()
    System.arraycopy(from, 0, numbers, 0, count)
    stamp = before + 2
  }

  /** those of a list whose first number tells how many there are in all
   *
   * @return false if they are written just now */
  def readList(to: Array[Double]): Boolean = {
    val before = stamp
    System.arraycopy(numbers, 0, to, 0, Math.clamp(numbers(0).toLong, 1, size))
    VarHandle.loadLoadFence()
    before % 2 == 0 && stamp == before
  }

  /** @return false if they are written just now: `to` is worth nothing then */
  def read(to: Array[Double]): Boolean = {
    val before = stamp
    System.arraycopy(numbers, 0, to, 0, size)
    VarHandle.loadLoadFence()
    before % 2 == 0 && stamp == before
  }
}
