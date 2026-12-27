package me.kright.prostor.vulkan

/** Whoever looks at lists while they are recorded, a tool: [[VulkanQueue.observer]]. */
trait VulkanListObserver {
  /** Between brackets, right after a bracket, a copy, or a scope with uses of its own ([[VulkanCommandList.use]]): the images are as the row has
   * left them, and commands may be added to the list. What is added is a row of the record, and nobody is told of it.
   *
   * By the thread that records the list, any thread. */
  def rowRecorded(list: VulkanCommandList, row: Int): Unit
}
