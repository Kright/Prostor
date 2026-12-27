package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.{vkCreateQueryPool, vkDestroyQueryPool}
import org.lwjgl.vulkan.VkQueryPoolCreateInfo

/** @param kind `VK_QUERY_TYPE_…` */
private[vulkan] final class VulkanQueryPool(device: VulkanDevice, kind: Int, count: Int) extends AutoCloseable {
  val handle: Long = VulkanCall.handle("vkCreateQueryPool") { (stack, made) =>
    vkCreateQueryPool(device.vk, VkQueryPoolCreateInfo.calloc(stack).sType$Default().queryType(kind).queryCount(count), null, made)
  }

  override def close(): Unit = vkDestroyQueryPool(device.vk, handle, null)
}
