package me.kright.prostor.scene.gpu

import me.kright.prostor.vulkan.{VulkanCommandList, VulkanListWatcher}

/** Whether something that a program has changed is in no list, or in one that was given up. By the thread that changes the scene, but for lists. */
private[scene] final class UnsentChange extends VulkanListWatcher {
  @volatile private var isUnsent = false

  def isWaiting: Boolean = isUnsent

  def mark(): Unit = isUnsent = true

  /** `list` has it, and all of it */
  def giveTo(list: VulkanCommandList): Unit = {
    isUnsent = false
    list.watch(this)
  }

  override def submitted(list: VulkanCommandList): Unit = ()

  override def givenUp(list: VulkanCommandList): Unit = mark()
}
