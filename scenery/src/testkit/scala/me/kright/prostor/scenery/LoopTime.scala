package me.kright.prostor.scenery

import java.lang.management.ManagementFactory
import java.nio.file.{Files, Path}

/** How long the thread that asks has worked, by the clock, on a core, and in the queue for one. */
final case class LoopTime(ms: Double, ofCore: Double, queued: Double) {
  def -(before: LoopTime): LoopTime = LoopTime(ms - before.ms, ofCore - before.ofCore, queued - before.queued)

  override def toString: String = f"$ms%.1f ms, on a core $ofCore%.1f, in the queue for one $queued%.1f"
}


object LoopTime {
  private val threads = ManagementFactory.getThreadMXBean.nn
  /** of Linux, for the thread that reads it: ns on a core, ns in the queue, turns */
  private val schedule = Path.of("/proc/thread-self/schedstat")

  /** the queue is 0 on another system than Linux */
  def now: LoopTime = {
    val queued = if (Files.exists(schedule)) Files.readString(schedule).split(' ')(1).toDouble else 0.0
    LoopTime(System.nanoTime * 1e-6, threads.getCurrentThreadCpuTime * 1e-6, queued * 1e-6)
  }
}
