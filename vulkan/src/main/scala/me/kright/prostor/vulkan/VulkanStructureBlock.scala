package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.vma.Vma.*
import org.lwjgl.util.vma.{VmaVirtualAllocationCreateInfo, VmaVirtualBlockCreateInfo}
import org.lwjgl.vulkan.KHRAccelerationStructure.VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_STORAGE_BIT_KHR
import org.lwjgl.vulkan.VK10.VK_SUCCESS
import org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT

import scala.util.Using

/** a buffer that [[VulkanStructure]]s share */
private[vulkan] final class VulkanStructureBlock(device: VulkanDevice, label: String, bytes: Long) extends AutoCloseable {
  private val scope = new CloseableScope

  val buffer: VulkanRawBuffer = scope(new VulkanRawBuffer(label, bytes,
    VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_STORAGE_BIT_KHR | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, VulkanMemory.Gpu)(using device))

  private val places: Long = scope.closeOnFailure(Using.resource(MemoryStack.stackPush()) { stack =>
    val made = stack.mallocPointer(1)
    VulkanCall.check(vmaCreateVirtualBlock(VmaVirtualBlockCreateInfo.calloc(stack).size(bytes), made), "vmaCreateVirtualBlock")
    made.get(0)
  })
  scope.onClose(vmaDestroyVirtualBlock(places))

  def isEmpty: Boolean = vmaIsVirtualBlockEmpty(places)

  /** null where there is no room */
  def take(size: Long): (allocation: Long, offset: Long) | Null = Using.resource(MemoryStack.stackPush()) { stack =>
    val allocation = stack.mallocPointer(1)
    val offset = stack.mallocLong(1)
    // 256 is what Vulkan asks of any structure
    val result = vmaVirtualAllocate(places, VmaVirtualAllocationCreateInfo.calloc(stack).size(size).alignment(256), allocation, offset)
    if (result == VK_SUCCESS) (allocation.get(0), offset.get(0)) else null
  }

  def give(allocation: Long): Unit = vmaVirtualFree(places, allocation)

  override def close(): Unit = scope.close()
}
