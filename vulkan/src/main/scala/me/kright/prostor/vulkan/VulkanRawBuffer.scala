package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.vma.Vma.*
import org.lwjgl.util.vma.{VmaAllocationCreateInfo, VmaAllocationInfo}
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK12.{VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, vkGetBufferDeviceAddress}
import org.lwjgl.vulkan.{VkBufferCreateInfo, VkBufferDeviceAddressInfo}

import java.lang.foreign.MemorySegment
import scala.util.Using

/** A buffer with its memory: what [[VulkanBuffer]], [[VulkanIndexBuffer]], [[VulkanReadback]] and the staging memory are made of. Its
 * close frees at once.
 *
 * @param usage flags `VK_BUFFER_USAGE_…` */
final class VulkanRawBuffer(val label: String, val bytes: Long, val usage: Int, val memory: VulkanMemory)(using device: VulkanDevice) extends AutoCloseable {
  require(bytes > 0, s"$label: a buffer of $bytes bytes")

  private val scope = new CloseableScope

  private val made: (handle: Long, allocation: Long, allocatedBytes: Long, mappedAddress: Long, strayedBytes: Long) = {
    Using.resource(MemoryStack.stackPush()) { stack =>
      val info = VkBufferCreateInfo.calloc(stack).sType$Default()
        .size(bytes)
        .usage(usage)
        .sharingMode(VK_SHARING_MODE_EXCLUSIVE)
      val request = VmaAllocationCreateInfo.calloc(stack)
        .usage(VMA_MEMORY_USAGE_AUTO)
        .flags(memory.access)
        // so there is nothing to flush after a write and to invalidate before a read
        .requiredFlags(if (memory.isMapped) VK_MEMORY_PROPERTY_HOST_COHERENT_BIT else 0)
      val buffer = stack.mallocLong(1)
      val allocated = stack.mallocPointer(1)
      val placed = VmaAllocationInfo.calloc(stack)
      val result = vmaCreateBuffer(device.allocator.handle, info, request, buffer, allocated, placed)
      if (result != VK_SUCCESS) {
        throw new VulkanException(s"$label: a buffer of $bytes bytes was not made, vmaCreateBuffer: ${VulkanCall.resultName(result)}")
      }

      (buffer.get(0), allocated.get(0), placed.size(), placed.pMappedData(), if (memory.isMapped) 0 else device.allocator.strayedOf(placed.size(), placed.memoryType()))
    }
  }

  val handle: Long = made.handle
  val allocation: Long = made.allocation
  val allocatedBytes: Long = made.allocatedBytes
  scope.onClose {
    vmaDestroyBuffer(device.allocator.handle, handle, allocation)
    device.allocator.strayedFreed(made.strayedBytes)
  }

  private val mapping: MappedMemory | Null = {
    if (!memory.isMapped) null
    else scope.addOrCloseScope(new MappedMemory(made.mappedAddress, bytes, isGuarded = device.instance.validation != VulkanValidation.Off))
  }

  /** null for [[VulkanMemory.Gpu]]; throws when the memory is freed, see [[MappedMemory]] about a segment kept from before */
  def mapped: MemorySegment | Null = if (mapping == null) null else mapping.segment

  scope.closeOnFailure {
    device.names.set(VK_OBJECT_TYPE_BUFFER, handle, label)
    vmaSetAllocationName(device.allocator.handle, allocation, label)
  }

  /** for shaders, 0 without `VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT` */
  val address: Long = {
    if ((usage & VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT) == 0) 0L
    else Using.resource(MemoryStack.stackPush()) { stack =>
      vkGetBufferDeviceAddress(device.vk, VkBufferDeviceAddressInfo.calloc(stack).sType$Default().buffer(handle))
    }
  }

  override def close(): Unit = scope.close()
}
