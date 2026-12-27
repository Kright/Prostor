package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK12.*

/** what one sample of `to` is made of at the end of a pass, inside its rectangle
 *
 * @param mode `VK_RESOLVE_MODE_…` */
enum VulkanResolve(val mode: Int) {
  /** of colour */
  case Average(to: VulkanImageView) extends VulkanResolve(VK_RESOLVE_MODE_AVERAGE_BIT)
  /** of depth, on every device */
  case Sample0(to: VulkanImageView) extends VulkanResolve(VK_RESOLVE_MODE_SAMPLE_ZERO_BIT)
  /** the farthest depth; needs [[VulkanFeature.DepthResolveMinMax]], as [[Max]] does */
  case Min(to: VulkanImageView) extends VulkanResolve(VK_RESOLVE_MODE_MIN_BIT)
  /** the nearest depth */
  case Max(to: VulkanImageView) extends VulkanResolve(VK_RESOLVE_MODE_MAX_BIT)

  def to: VulkanImageView
}
