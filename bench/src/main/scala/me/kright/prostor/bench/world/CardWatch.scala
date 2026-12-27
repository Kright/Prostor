package me.kright.prostor.bench.world

import com.sun.management.OperatingSystemMXBean
import me.kright.prostor.vulkan.{VulkanDevice, VulkanTicket}

import java.lang.management.ManagementFactory
import java.util.concurrent.LinkedBlockingQueue
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Two threads beside a loop: one learns when the card is done with each frame, the other what memory is taken, ten times a second. The loop is asked for
 * nothing but tickets. */
final class CardWatch(trace: FrameTrace)(using device: VulkanDevice) extends AutoCloseable {
  private val waiting = new LinkedBlockingQueue[(Int, VulkanTicket)]()
  private val samples = ArrayBuffer[MemorySample]()
  private val system = ManagementFactory.getPlatformMXBean(classOf[OperatingSystemMXBean])
  @volatile private var isOver = false

  private val ofFrames = Thread.ofPlatform().daemon().start { () =>
    var next = waiting.take()
    while (next._1 >= 0) {
      next._2.await()
      trace.doneNs(next._1) = System.nanoTime()
      next = waiting.take()
    }
  }

  private val ofMemory = Thread.ofPlatform().daemon().start { () =>
    while (!isOver) {
      sample()
      Thread.sleep(100)
    }
  }

  def watch(frame: Int, ticket: VulkanTicket): Unit = waiting.add((frame, ticket))

  def memory: ArraySeq[MemorySample] = samples.synchronized(ArraySeq.from(samples))

  /** after all frames that are watched are done */
  override def close(): Unit = {
    waiting.add((-1, VulkanTicket.done))
    ofFrames.join()
    isOver = true
    ofMemory.join()
  }

  private def sample(): Unit = {
    val (ofCard, beside) = device.allocator.heaps.partition(_.deviceLocal)
    val largest = ofCard.maxBy(_.bytes)
    val others = Math.max(0, system.getCpuLoad - system.getProcessCpuLoad)
    samples.synchronized(samples += MemorySample(System.nanoTime(), largest.usedBytes, largest.ownBytes, beside.map(_.ownBytes).sum, largest.budgetBytes, others))
  }
}
