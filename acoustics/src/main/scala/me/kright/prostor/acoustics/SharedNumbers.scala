package me.kright.prostor.acoustics

import java.lang.invoke.VarHandle

/** Numbers that one thread writes and others read, all of one writing or none; nobody waits. */
private[acoustics] final class SharedNumbers(size: Int) {
  private val numbers = new Array[Double](size)
  /** odd while they are written */
  @volatile private var stamp = 0

  def write(from: Array[Double]): Unit = {
    val before = stamp
    stamp = before + 1
    VarHandle.storeStoreFence()
    System.arraycopy(from, 0, numbers, 0, size)
    stamp = before + 2
  }

  /** @return false if they are written just now: `to` is worth nothing then */
  def read(to: Array[Double]): Boolean = {
    val before = stamp
    System.arraycopy(numbers, 0, to, 0, size)
    VarHandle.loadLoadFence()
    before % 2 == 0 && stamp == before
  }
}
