package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanDevice, VulkanFrame, VulkanFrameHistory}

/** The first frame that is recorded with what its passes use from its beginning, for a [[FrameGraph]] of it: the queue is observed until the [[close]]. It is there a frame or two after the
 * next. The owner of the queue. */
final class ObservedFrame(history: VulkanFrameHistory)(using device: VulkanDevice) extends AutoCloseable {
  private val number = history.openNumber + 1
  /** null where a panel or a tool of the program observes the queue: then all is recorded already */
  private var recorder = SharedRecorder.join(device.queue)

  /** null until the GPU is done with it; good until the next frames, which are recorded into the same objects */
  def ready: VulkanFrame | Null = {
    val frame = history.completed
    if (frame != null && frame.number >= number) frame else null
  }

  override def close(): Unit = {
    val joined = recorder
    if (joined != null) joined.leave(device.queue)
    recorder = null
  }
}
