package me.kright.prostor.sound.mixing

import scala.collection.mutable.ArrayBuffer

/** Rings that nobody uses now, by the power of two of their size. */
private[mixing] final class RingPool {
  private val free = Array.fill(32)(new ArrayBuffer[DelayRing])

  def take(size: Int): DelayRing = {
    val same = free(Integer.numberOfTrailingZeros(size))
    if (same.isEmpty) return new DelayRing(size)
    val ring = same.remove(same.size - 1)
    ring.clear()
    ring
  }

  def give(ring: DelayRing): Unit = free(Integer.numberOfTrailingZeros(ring.size)) += ring
}
