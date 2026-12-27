package me.kright.prostor.importer

import java.lang.foreign.{Arena, MemorySegment}
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/** The first allocation by a thread of a pool waits for `release`, whatever interrupts it: a job of a helper that takes as long as a test wants. */
final class HeldArena(arena: Arena) extends Arena {
  val began = CountDownLatch(1)
  val release = CountDownLatch(1)
  val ended = CountDownLatch(1)
  private val count = AtomicInteger()

  def allocate(byteSize: Long, byteAlignment: Long): MemorySegment = {
    val held = Thread.currentThread.getName.startsWith("pool-") && count.getAndIncrement() == 0
    if (held) {
      began.countDown()
      var interrupted = false
      while (release.getCount > 0) {
        try release.await() catch { case _: InterruptedException => interrupted = true }
      }
      if (interrupted) Thread.currentThread.interrupt()
    }
    val result = arena.allocate(byteSize, byteAlignment)
    if (held) ended.countDown()
    result
  }

  def scope(): MemorySegment.Scope = arena.scope

  def close(): Unit = arena.close()
}
