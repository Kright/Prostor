package me.kright.prostor.sound

import java.lang.management.ManagementFactory

/** Time that this thread has had a core, and not that of the clock: what others do on a busy machine is not in it, and neither is what other threads do for this one. */
object ProcessorTime {
  private val threads = ManagementFactory.getThreadMXBean.nn

  /** seconds */
  def of(body: => Unit): Double = {
    val from = threads.getCurrentThreadCpuTime
    body
    (threads.getCurrentThreadCpuTime - from) / 1e9
  }

  /** µs of one, of the later half of so many: the first ones are not compiled yet. The median of means of some in a row, for the clock of Windows goes by steps of 15.6 ms */
  def medianUs(count: Int)(body: Int => Unit): Double = {
    val inRow = Math.max(1, count / 2 / groups)
    val first = count - groups * inRow
    for (i <- 0 until first) body(i)
    Array.tabulate(groups)(group => of(for (i <- 0 until inRow) body(first + group * inRow + i)) * 1e6 / inRow).sorted.apply(groups / 2)
  }

  private inline val groups = 15
}
