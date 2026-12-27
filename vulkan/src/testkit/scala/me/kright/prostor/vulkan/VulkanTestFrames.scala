package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** Empty frames beside loaders, and what the uploads of each have sent. A frame is in time if it was submitted so soon after the one before that
 * [[VulkanUploads.awaitRoom]] waits for it, however busy the machine is; for others loaders do not wait. */
final class VulkanTestFrames(using device: VulkanDevice) extends AutoCloseable {
  private val frames = new VulkanFrames(kept = 10_000)
  /** at most: from before the submit of the frame before to after its own */
  private val sinceSubmitNs = ArrayBuffer[Long]()
  private var beforeSubmitNs = System.nanoTime()
  frame()

  def frame(): Unit = {
    frames.await()
    val previousNs = beforeSubmitNs
    beforeSubmitNs = System.nanoTime()
    frames.frame(_ => ())
    sinceSubmitNs += System.nanoTime() - previousNs
  }

  def countInTime: Int = sinceSubmitNs.count(isInTime)

  /** After the loaders are done: the most bytes in one frame of those in time. */
  def mostUploaded(): Long = {
    device.queue.flush()
    frame()
    device.queue.flush().await()
    frames.await()
    assert(frames.history.length == sinceSubmitNs.length)
    val uploaded = for (i <- sinceSubmitNs.indices if isInTime(sinceSubmitNs(i))) yield {
      VulkanReport.of(frames.history(i)).rows.filter(_.label == "uploads").map(_.bytes).sum
    }
    uploaded.max
  }

  override def close(): Unit = frames.close()

  private def isInTime(ns: Long): Boolean = ns < 100_000_000L
}
