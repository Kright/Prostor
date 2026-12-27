package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.*

enum VulkanWrap(val vk: Int) derives CanEqual {
  case Repeat extends VulkanWrap(VK_SAMPLER_ADDRESS_MODE_REPEAT)
  case Mirror extends VulkanWrap(VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT)
  case ClampToEdge extends VulkanWrap(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
  /** transparent black past the edge */
  case ClampToBorder extends VulkanWrap(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER)
}
