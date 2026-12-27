package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope

/** lists used again, the one given back first is taken first; any thread */
private[vulkan] final class VulkanListPool(device: VulkanDevice) extends AutoCloseable {
  private val natives = new CloseableScope
  private val free = new java.util.ArrayDeque[VulkanCommandList]()

  def take(): VulkanCommandList = synchronized {
    val used = free.pollFirst()
    if (used != null) used
    else {
      device.lifetimes.requireOpen()
      val made = new VulkanCommandList(device)
      natives(made.natives)
      made
    }
  }

  def give(list: VulkanCommandList): Unit = synchronized(free.addLast(list))

  /** the lists somebody still holds are freed too */
  override def close(): Unit = synchronized(natives.close())
}
