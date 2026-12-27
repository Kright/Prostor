package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.*

/** of the depth test and of a comparing sampler; with a reversed depth nearer is greater */
enum VulkanCompare(val vk: Int) derives CanEqual {
  case Greater extends VulkanCompare(VK_COMPARE_OP_GREATER)
  case GreaterOrEqual extends VulkanCompare(VK_COMPARE_OP_GREATER_OR_EQUAL)
  /** after a pass that has drawn the depth of the same triangles; both shaders say `invariant gl_Position` */
  case Equal extends VulkanCompare(VK_COMPARE_OP_EQUAL)
  /** what lies behind */
  case Less extends VulkanCompare(VK_COMPARE_OP_LESS)
  case LessOrEqual extends VulkanCompare(VK_COMPARE_OP_LESS_OR_EQUAL)
  case NotEqual extends VulkanCompare(VK_COMPARE_OP_NOT_EQUAL)
  case Never extends VulkanCompare(VK_COMPARE_OP_NEVER)
  case Always extends VulkanCompare(VK_COMPARE_OP_ALWAYS)
}
