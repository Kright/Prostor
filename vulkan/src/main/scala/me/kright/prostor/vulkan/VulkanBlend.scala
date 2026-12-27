package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.*

/** What a colour of a shader makes of the one it is drawn over: `source` × the first + `destination` × the second. Alpha is taken
 * whole, so the target gathers how much of it is covered.
 *
 * @param source `VK_BLEND_FACTOR_…` */
enum VulkanBlend(val source: Int, val destination: Int) derives CanEqual {
  case Opaque extends VulkanBlend(VK_BLEND_FACTOR_ONE, VK_BLEND_FACTOR_ZERO)
  case Alpha extends VulkanBlend(VK_BLEND_FACTOR_SRC_ALPHA, VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA)
  /** the shader has multiplied the colour by alpha, all of it or a part: the glare of glass is not */
  case Premultiplied extends VulkanBlend(VK_BLEND_FACTOR_ONE, VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA)
  case Add extends VulkanBlend(VK_BLEND_FACTOR_ONE, VK_BLEND_FACTOR_ONE)

  /** then a shader writes it for an image without an alpha too */
  def readsAlpha: Boolean = destination == VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA
}
