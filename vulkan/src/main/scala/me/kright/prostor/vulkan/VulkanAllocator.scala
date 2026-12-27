package me.kright.prostor.vulkan

import me.kright.prostor.natives.LwjglNatives
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.vma.Vma
import org.lwjgl.util.vma.Vma.*
import org.lwjgl.util.vma.{VmaAllocatorCreateInfo, VmaBudget, VmaVulkanFunctions}
import org.lwjgl.vulkan.VK10.{VK_MAX_MEMORY_HEAPS, VK_MEMORY_HEAP_DEVICE_LOCAL_BIT, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT, vkGetPhysicalDeviceMemoryProperties}
import org.lwjgl.vulkan.VK13.VK_API_VERSION_1_3
import org.lwjgl.vulkan.{VkDevice, VkPhysicalDeviceMemoryProperties}

import java.util.concurrent.atomic.AtomicLong
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The memory of a device, by VMA; any thread.
 *
 * @param heapBytes no more is taken of any heap */
final class VulkanAllocator(physical: VulkanPhysicalDevice, vk: VkDevice, hasBudget: Boolean, heapBytes: Long) extends AutoCloseable {
  LwjglNatives.load("lwjgl-vma", classOf[Vma])
  val handle: Long = Using.resource(MemoryStack.stackPush()) { stack =>
    val instance = physical.instance.vk
    val info = VmaAllocatorCreateInfo.calloc(stack)
      .flags(VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT | (if (hasBudget) VMA_ALLOCATOR_CREATE_EXT_MEMORY_BUDGET_BIT else 0))
      .instance(instance)
      .physicalDevice(physical.vk)
      .device(vk)
      .pVulkanFunctions(VmaVulkanFunctions.calloc(stack).set(instance, vk))
      .vulkanApiVersion(VK_API_VERSION_1_3)
      .preferredLargeHeapBlockSize(64L << 20)
    if (heapBytes < Long.MaxValue) {
      val limits = stack.mallocLong(VK_MAX_MEMORY_HEAPS)
      for (i <- 0 until VK_MAX_MEMORY_HEAPS) limits.put(i, heapBytes)
      info.pHeapSizeLimit(limits)
    }
    val made = stack.mallocPointer(1)
    VulkanCall.check(vmaCreateAllocator(info, made), "vmaCreateAllocator")
    made.get(0)
  }

  /** bits of the types of memory that a card with its own reads over the bus */
  private val typesOverBus: Int = if (!physical.discrete) 0 else Using.resource(MemoryStack.stackPush()) { stack =>
    val properties = VkPhysicalDeviceMemoryProperties.malloc(stack)
    vkGetPhysicalDeviceMemoryProperties(physical.vk, properties)
    (0 until properties.memoryTypeCount()).filter(i => (properties.memoryTypes(i).propertyFlags() & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT) == 0).foldLeft(0)(_ | 1 << _)
  }
  private val strayed = new AtomicLong

  /** Bytes of the buffers and images there are that were to lie in the memory of the card and found no room: it reads them over the bus. 0 where there is
   * one memory for both. Asks nobody, so it is for every frame. */
  def strayedBytes: Long = strayed.get

  /** @param bytes asked for in the memory of the card
   * @return those that are not there; who frees them says so by [[strayedFreed]] */
  private[vulkan] def strayedOf(bytes: Long, memoryType: Int): Long = {
    if ((typesOverBus >>> memoryType & 1) == 0) 0
    else {
      strayed.addAndGet(bytes)
      bytes
    }
  }

  private[vulkan] def strayedFreed(bytes: Long): Unit = strayed.addAndGet(-bytes)

  /** as they are now; asks the driver, so not for every frame */
  def heaps: ArraySeq[VulkanMemoryHeap] = Using.resource(MemoryStack.stackPush()) { stack =>
    val properties = VkPhysicalDeviceMemoryProperties.malloc(stack)
    vkGetPhysicalDeviceMemoryProperties(physical.vk, properties)
    // VMA asks the driver again at a new frame, else only after 30 calls of its own: what others take would not be seen
    vmaSetCurrentFrameIndex(handle, 0)
    val budgets = VmaBudget.malloc(properties.memoryHeapCount(), stack)
    vmaGetHeapBudgets(handle, budgets)

    ArraySeq.tabulate(properties.memoryHeapCount()) { i =>
      val heap = properties.memoryHeaps(i)
      val budget = budgets.get(i)
      VulkanMemoryHeap(
        deviceLocal = (heap.flags() & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) != 0,
        bytes = heap.size(),
        usedBytes = budget.usage(),
        budgetBytes = budget.budget(),
        ownBytes = budget.statistics().allocationBytes(),
      )
    }
  }

  override def close(): Unit = vmaDestroyAllocator(handle)
}
