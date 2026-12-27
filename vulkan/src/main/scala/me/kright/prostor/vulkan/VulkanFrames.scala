package me.kright.prostor.vulkan

/** The pace of frames: the CPU is ahead of the GPU by [[inFlight]] frames at most. It knows no window. The owner of the queue only, one
 * for a device at a time.
 *
 * @param inFlight frames that the GPU may have not done while the CPU goes on
 * @param kept     frames of [[history]] */
final class VulkanFrames(val inFlight: Int = 2, kept: Int = 120)(using val device: VulkanDevice) extends AutoCloseable {
  require(inFlight >= 1, s"$inFlight frames in flight")
  device.queue.requireOwner()
  if (device.queue.history != null) throw new IllegalStateException(s"$device has frames already, they are not closed")

  val history: VulkanFrameHistory = new VulkanFrameHistory(kept)
  device.queue.history = history

  private var awaitedNs = 0L

  /** Before the input of the next frame is read: waits for the GPU to be done with the frame of [[inFlight]] frames ago. */
  def await(timeoutNs: Long = device.physical.patienceNs): Unit = {
    requireOpen()
    val begun = System.nanoTime()
    try device.queue.await(history.ticketBefore(inFlight), timeoutNs)
    finally awaitedNs += System.nanoTime() - begun
  }

  /** Records a list and submits it, which ends the frame; never waits. A body that throws drops the list and ends nothing: what was
   * submitted since the frame before is of the next one. */
  inline def frame(inline body: VulkanCommandList => Unit): VulkanTicket = {
    requireOpen()
    val begun = System.nanoTime()
    submit(device.queue.record("frame")(body), begun)
  }

  /** the queue goes on without a history */
  override def close(): Unit = {
    device.queue.requireOwner()
    if (device.queue.history eq history) device.queue.history = null
  }

  private[vulkan] def requireOpen(): Unit = {
    device.queue.requireOwner()
    if (device.queue.history ne history) throw new IllegalStateException(s"the frames of $device are closed")
  }

  private[vulkan] def submit(list: VulkanCommandList, begun: Long): VulkanTicket = {
    val before = device.queue.timeline.last
    try device.queue.submitOwn(list)
    finally {
      // a message of validation is thrown when the frame is already sent
      if (device.queue.timeline.last != before) {
        history.end(VulkanTicket(device.queue.timeline.last), cpuBeginNs = begun, awaitNs = awaitedNs)
        awaitedNs = 0
      }
    }
  }
}
