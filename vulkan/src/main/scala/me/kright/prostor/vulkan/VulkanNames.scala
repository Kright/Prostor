package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.EXTDebugUtils.vkSetDebugUtilsObjectNameEXT
import org.lwjgl.vulkan.{VkDebugUtilsObjectNameInfoEXT, VkDevice}

/** names of objects for RenderDoc and for the messages of validation; does nothing without VK_EXT_debug_utils */
final class VulkanNames(vk: VkDevice, enabled: Boolean) {
  /** @param objectType a `VK_OBJECT_TYPE_…` */
  def set(objectType: Int, handle: Long, label: String): Unit = {
    if (!enabled) return
    val stack = MemoryStack.stackPush()
    try {
      val info = VkDebugUtilsObjectNameInfoEXT.calloc(stack).sType$Default()
        .objectType(objectType)
        .objectHandle(handle)
        .pObjectName(stack.UTF8(label))
      VulkanCall.check(vkSetDebugUtilsObjectNameEXT(vk, info), "vkSetDebugUtilsObjectNameEXT")
    } finally stack.close()
  }
}
