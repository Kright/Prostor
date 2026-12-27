package me.kright.prostor.vulkan

/** Whoever hands something to a list and must take it back if the list never runs: [[VulkanCommandList.watch]]. One of the two is called,
 * once. It may upload, but not submit or wait. What it throws is thrown by the submit or the close, when all is done and all others are told. */
trait VulkanListWatcher {
  /** by the owner of the queue, in the submit */
  protected[vulkan] def submitted(list: VulkanCommandList): Unit

  /** The list was closed without a submit, for its body threw or nobody wanted it: nothing of it will run. By who closes it. */
  protected[vulkan] def givenUp(list: VulkanCommandList): Unit
}
