package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, withLock}
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.vkQueueSubmit2

import java.util.concurrent.locks.ReentrantLock
import scala.util.Using

/** The device of a program with an engine of its own, by plain calls of LWJGL.
 *
 * @param enabled the optional features it switches on beside those the wrapper always needs
 * @param leftOut what it has forgotten */
final class VulkanHostDevice(val instance: VulkanHostInstance,
                             physical: VkPhysicalDevice,
                             val enabled: Set[VulkanFeature],
                             leftOut: Set[FeatureBit] = Set.empty) extends AutoCloseable {
  private val scope = new CloseableScope
  val family: Int = 0
  val lock: ReentrantLock = new ReentrantLock

  val vk: VkDevice = Using.resource(MemoryStack.stackPush()) { stack =>
    val chain = new FeatureChain(stack)
    val bits = VulkanNeeds.always.map(_.bit) ++ enabled.flatMap(_.bits)
    if (leftOut.isEmpty) chain.enableNeeds(enabled) else bits.filterNot(leftOut.contains).foreach(chain.enable)
    val queues = VkDeviceQueueCreateInfo.calloc(1, stack).sType$Default().queueFamilyIndex(family).pQueuePriorities(stack.floats(1f))
    val info = VkDeviceCreateInfo.calloc(stack).sType$Default()
      .pNext(chain.head.address())
      .pQueueCreateInfos(queues)
      .ppEnabledExtensionNames(VulkanInstance.pointersTo(enabled.flatMap(_.extensions), stack))
    val made = stack.mallocPointer(1)
    VulkanCall.check(vkCreateDevice(physical, info, null, made), "vkCreateDevice")
    new VkDevice(made.get(0), physical, info)
  }
  scope.onClose(vkDestroyDevice(vk, null))

  val queue: VkQueue = Using.resource(MemoryStack.stackPush()) { stack =>
    val made = stack.mallocPointer(1)
    vkGetDeviceQueue(vk, family, 0, made)
    new VkQueue(made.get(0), vk)
  }

  private val pool = VulkanCall.handle("vkCreateCommandPool") { (stack, made) =>
    vkCreateCommandPool(vk, VkCommandPoolCreateInfo.calloc(stack).sType$Default().queueFamilyIndex(family), null, made)
  }
  scope.onClose(vkDestroyCommandPool(vk, pool, null))

  private val fence = VulkanCall.handle("vkCreateFence")((stack, made) => vkCreateFence(vk, VkFenceCreateInfo.calloc(stack).sType$Default(), null, made))
  scope.onClose(vkDestroyFence(vk, fence, null))

  /** submits under the lock and waits for the GPU */
  def run(record: (VkCommandBuffer, MemoryStack) => Unit): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val made = stack.mallocPointer(1)
    val info = VkCommandBufferAllocateInfo.calloc(stack).sType$Default().commandPool(pool).level(VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1)
    VulkanCall.check(vkAllocateCommandBuffers(vk, info, made), "vkAllocateCommandBuffers")
    val commands = new VkCommandBuffer(made.get(0), vk)
    VulkanCall.check(vkBeginCommandBuffer(commands, VkCommandBufferBeginInfo.calloc(stack).sType$Default()), "vkBeginCommandBuffer")
    record(commands, stack)
    VulkanCall.check(vkEndCommandBuffer(commands), "vkEndCommandBuffer")

    val submit = VkSubmitInfo2.calloc(1, stack).sType$Default()
      .pCommandBufferInfos(VkCommandBufferSubmitInfo.calloc(1, stack).sType$Default().commandBuffer(commands))
    lock.withLock(VulkanCall.check(vkQueueSubmit2(queue, submit, fence), "vkQueueSubmit2"))
    VulkanCall.check(vkWaitForFences(vk, fence, true, 60_000_000_000L), "vkWaitForFences")
    VulkanCall.check(vkResetFences(vk, fence), "vkResetFences")
    vkFreeCommandBuffers(vk, pool, commands)
  }

  /** memory of its own for what asks for it */
  def allocate(needs: VkMemoryRequirements, properties: Int): Long = VulkanCall.handle("vkAllocateMemory") { (stack, made) =>
    val memory = VkPhysicalDeviceMemoryProperties.calloc(stack)
    vkGetPhysicalDeviceMemoryProperties(physical, memory)
    val index = (0 until memory.memoryTypeCount()).find { i =>
      (needs.memoryTypeBits() & (1 << i)) != 0 && (memory.memoryTypes(i).propertyFlags() & properties) == properties
    }.get
    vkAllocateMemory(vk, VkMemoryAllocateInfo.calloc(stack).sType$Default().allocationSize(needs.size()).memoryTypeIndex(index), null, made)
  }

  override def close(): Unit = scope.close()
}
