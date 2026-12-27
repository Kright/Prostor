package me.kright.prostor.vulkan

/** A program ready to draw, found again by [[VulkanProgram.pipeline]] and freed with the program. */
final class VulkanPipeline private[vulkan](val program: VulkanProgram,
                                           val state: VulkanPipelineState,
                                           val targets: VulkanTargetFormats,
                                           firstHandle: Long,
                                           firstMadeInNs: Long) {
  @volatile private var currentHandle = firstHandle
  @volatile private var tookNs = firstMadeInNs

  /** `VkPipeline`, another after [[VulkanProgram.become]] */
  def handle: Long = currentHandle

  /** what the driver took */
  def madeInNs: Long = tookNs

  private[vulkan] def follow(next: VulkanPipeline): Unit = {
    currentHandle = next.handle
    tookNs = next.madeInNs
  }

  def isFor(otherState: VulkanPipelineState, otherTargets: VulkanTargetFormats): Boolean = isInto(otherTargets) && state == otherState

  def isInto(otherTargets: VulkanTargetFormats): Boolean = (targets eq otherTargets) || targets == otherTargets
}
