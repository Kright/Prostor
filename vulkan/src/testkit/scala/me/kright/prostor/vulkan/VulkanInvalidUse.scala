package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkBufferCreateInfo

import scala.util.Using

object VulkanInvalidUse {
  /** the validation layer objects to it, the drivers do it as if nothing were wrong */
  def bufferOfNoBytes(device: VulkanDevice): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val info = VkBufferCreateInfo.calloc(stack).sType$Default()
      .size(0)
      .usage(VK_BUFFER_USAGE_VERTEX_BUFFER_BIT)
      .sharingMode(VK_SHARING_MODE_EXCLUSIVE)
    val handle = stack.mallocLong(1)
    VulkanCall.check(vkCreateBuffer(device.vk, info, null, handle), "vkCreateBuffer")
    vkDestroyBuffer(device.vk, handle.get(0), null)
  }
}
