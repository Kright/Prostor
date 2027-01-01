package me.kright.prostor.osm.source

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.{AtomicInteger, AtomicReferenceArray}

/** Things of the disk by their numbers, read when somebody asks; so many of them stay as were read last. Any thread, and none waits for another: two may read the same.
 *
 * @param count of all there are
 * @param most  that stay */
private[osm] final class RecentlyRead[T <: AnyRef](count: Int, most: Int)(read: Int => T) {
  private given CanEqual[T | Null, Null] = CanEqual.derived
  private val held = new AtomicReferenceArray[T | Null](count)
  private val order = new ConcurrentLinkedQueue[Integer]
  private val size = new AtomicInteger

  def apply(number: Int): T = {
    val known = held.get(number)
    if (known != null) known else fetch(number)
  }

  private def fetch(number: Int): T = {
    val value = read(number)
    if (held.compareAndSet(number, null, value)) {
      order.add(number)
      if (size.incrementAndGet() > most) {
        held.set(order.remove(), null)
        size.decrementAndGet()
      }
    }
    value
  }
}
