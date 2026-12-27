package me.kright.prostor.vulkan

/** does the same whatever became of the list */
final class VulkanTestActor(act: VulkanCommandList => Unit) extends VulkanListWatcher {
  override def submitted(list: VulkanCommandList): Unit = act(list)

  override def givenUp(list: VulkanCommandList): Unit = act(list)
}
