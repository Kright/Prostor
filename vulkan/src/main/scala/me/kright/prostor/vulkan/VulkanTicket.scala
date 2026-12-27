package me.kright.prostor.vulkan

/** What a submit has sent, or will send: a value of the queue's timeline. Any thread may ask it. */
opaque type VulkanTicket = Long


object VulkanTicket {
  given CanEqual[VulkanTicket, VulkanTicket] = CanEqual.derived

  /** done from the start */
  val done: VulkanTicket = 0L

  private[vulkan] def apply(value: Long): VulkanTicket = value

  extension (ticket: VulkanTicket) {
    def value: Long = ticket

    /** never waits; true for all on a lost device */
    def isDone(using device: VulkanDevice): Boolean = device.queue.timeline.isDone(ticket)

    /** Whether the owner of the queue has waited for it or for a later one, as [[VulkanFrames.await]] does: unlike [[isDone]] it does not depend on how fast the
     * GPU is, so what is decided by it is the same in each run. Never waits; true for all on a lost device. */
    def isAwaited(using device: VulkanDevice): Boolean = device.queue.isAwaited(ticket)

    /** Waits for the GPU. For what is not submitted yet it submits on the thread of `queue.owner`, and waits for the owner on another. */
    def await(timeoutNs: Long)(using device: VulkanDevice): Unit = device.queue.await(ticket, timeoutNs)

    /** for the `patienceNs` of the device */
    def await()(using device: VulkanDevice): Unit = ticket.await(device.physical.patienceNs)
  }
}
