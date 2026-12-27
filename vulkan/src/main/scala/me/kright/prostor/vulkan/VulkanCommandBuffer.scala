package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.{VkCommandBuffer, VkCommandBufferAllocateInfo, VkCommandBufferBeginInfo, VkCommandPoolCreateInfo}

import scala.util.Using

/** a command buffer with a pool of its own, so any thread may record it while others record theirs */
final class VulkanCommandBuffer(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope

  val pool: Long = VulkanCall.handle("vkCreateCommandPool") { (stack, made) =>
    val info = VkCommandPoolCreateInfo.calloc(stack).sType$Default()
      .flags(VK_COMMAND_POOL_CREATE_TRANSIENT_BIT)
      .queueFamilyIndex(device.queue.family)
    vkCreateCommandPool(device.vk, info, null, made)
  }
  scope.onClose(vkDestroyCommandPool(device.vk, pool, null))

  val vk: VkCommandBuffer = scope.closeOnFailure {
    Using.resource(MemoryStack.stackPush()) { stack =>
      val info = VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
        .commandPool(pool)
        .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY)
        .commandBufferCount(1)
      val made = stack.mallocPointer(1)
      VulkanCall.check(vkAllocateCommandBuffers(device.vk, info, made), "vkAllocateCommandBuffers")
      new VkCommandBuffer(made.get(0), device.vk)
    }
  }

  private val beginInfo = scope(VkCommandBufferBeginInfo.calloc().sType$Default().flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT))

  /** its name for the validation layer, "" before the first: to give it again would make objects of LWJGL that HotSpot does not always take away */
  private var named = ""

  /** forgets what was recorded; the GPU must be done with it */
  def begin(label: String): Unit = {
    VulkanCall.check(vkResetCommandPool(device.vk, pool, 0), "vkResetCommandPool")
    if (label != named) {
      device.names.set(VK_OBJECT_TYPE_COMMAND_BUFFER, vk.address(), label)
      named = label
    }
    VulkanCall.check(vkBeginCommandBuffer(vk, beginInfo), "vkBeginCommandBuffer")
  }

  def end(): Unit = VulkanCall.check(vkEndCommandBuffer(vk), "vkEndCommandBuffer")

  override def close(): Unit = scope.close()
}
