package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkFenceCreateInfo

/** the smallest resource there is */
final class VulkanTestFence(label: String)(using VulkanDevice) extends VulkanResource(label) {
  val handle: Long = VulkanCall.handle("vkCreateFence") { (stack, made) =>
    vkCreateFence(device.vk, VkFenceCreateInfo.calloc(stack).sType$Default(), null, made)
  }
  scope.onClose(vkDestroyFence(device.vk, handle, null))
  device.names.set(VK_OBJECT_TYPE_FENCE, handle, label)
  made()

  override def allocatedBytes: Long = 0L

  override def shape: String = "a fence"
}
