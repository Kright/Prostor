package me.kright.prostor.loading

import me.kright.prostor.vulkan.VulkanTestThread

import java.util.concurrent.{ConcurrentLinkedQueue, Executor}

/** keeps the work it is given until a test asks for it */
final class HeldExecutor extends Executor {
  val held = new ConcurrentLinkedQueue[Runnable]()

  override def execute(work: Runnable): Unit = held.add(work)

  /** the first of it, on a thread of its own */
  def begin(): VulkanTestThread = {
    val work = held.poll().nn
    new VulkanTestThread("loader")({
      work.run()
      if (Thread.interrupted()) throw new IllegalStateException("the thread is given back interrupted")
    })
  }

  def runAll(): Unit = while (!held.isEmpty) begin().join()
}
