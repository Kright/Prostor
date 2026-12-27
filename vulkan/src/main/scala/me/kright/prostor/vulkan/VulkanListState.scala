package me.kright.prostor.vulkan

enum VulkanListState derives CanEqual {
  /** of the thread that began it */
  case Recording
  /** to be submitted once, or closed */
  case Recorded
  case Submitted
  /** closed, or done and waiting to be used again */
  case Closed
}
