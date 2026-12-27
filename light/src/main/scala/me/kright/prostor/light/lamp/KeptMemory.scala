package me.kright.prostor.light.lamp

import me.kright.prostor.vulkan.{VulkanCommandList, VulkanListWatcher}

/** What stays on the GPU from list to list and is changed by each in its turn. A list that has read it and is to have it otherwise takes memory of its own:
 * a write would have to wait for those reads, and nobody declares them. One thread at a time; lists are submitted in the order in which they come here. */
private[light] abstract class KeptMemory extends VulkanListWatcher, AutoCloseable {
  /** has it, and is not submitted */
  private var reader: VulkanCommandList | Null = null

  /** what the last list has written may never have come */
  def changeAll(): Unit

  /** @return false if the list has it already */
  def give(list: VulkanCommandList): Boolean = {
    val isFirst = reader ne list
    if (isFirst) {
      reader = list
      list.watch(this)
    }
    isFirst
  }

  override def submitted(list: VulkanCommandList): Unit = if (reader eq list) reader = null

  override def givenUp(list: VulkanCommandList): Unit = {
    if (reader eq list) reader = null
    changeAll()
  }
}
