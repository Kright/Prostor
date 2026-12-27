package me.kright.prostor.scene.caster

import me.kright.prostor.vulkan.{VulkanCommandList, VulkanListWatcher}

/** Counts frames by their lists: however many viewpoints a list has, it is one. */
private[scene] final class FrameCount extends VulkanListWatcher {
  /** null once it is submitted or given up, for the object is used again */
  @volatile private var last: VulkanCommandList | Null = null
  private var count = 0

  def current: Int = count

  def next(list: VulkanCommandList): Unit = {
    if (!(last eq list)) {
      last = list
      count += 1
      list.watch(this)
    }
  }

  override def submitted(list: VulkanCommandList): Unit = if (last eq list) last = null

  override def givenUp(list: VulkanCommandList): Unit = submitted(list)
}
