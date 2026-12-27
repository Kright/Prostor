package me.kright.prostor.vulkan.struct

import com.sun.management.ThreadMXBean

import java.lang.management.ManagementFactory

object ThreadAllocations {
  private val threads = ManagementFactory.getThreadMXBean.asInstanceOf[ThreadMXBean]

  /** bytes this thread has allocated in `body` */
  inline def during(inline body: Unit): Long = {
    val before = total()
    body
    total() - before
  }

  def total(): Long = threads.getCurrentThreadAllocatedBytes
}
