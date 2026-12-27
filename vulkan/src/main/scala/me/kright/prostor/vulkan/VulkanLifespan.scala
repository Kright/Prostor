package me.kright.prostor.vulkan

/** The time in which commands may use resources: from the beginning of a list to the moment the GPU is done with it, or the list is
 * closed. What is closed meanwhile is freed after it. Its fields belong to [[VulkanLifetimes]]. */
final class VulkanLifespan {
  private[vulkan] var label = ""
  /** by the clock of [[VulkanLifetimes]] */
  private[vulkan] var begunAt = 0L
}
