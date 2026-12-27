package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.{VK_CULL_MODE_BACK_BIT, VK_CULL_MODE_FRONT_BIT, VK_CULL_MODE_NONE}

/** the triangles that are not drawn; the front of one is where its vertices go counter-clockwise, seen with y up */
enum VulkanCull(val vk: Int) derives CanEqual {
  case None extends VulkanCull(VK_CULL_MODE_NONE)
  case Back extends VulkanCull(VK_CULL_MODE_BACK_BIT)
  case Front extends VulkanCull(VK_CULL_MODE_FRONT_BIT)
}
