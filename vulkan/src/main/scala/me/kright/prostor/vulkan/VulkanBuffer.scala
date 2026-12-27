package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, GpuStruct}
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT

import java.lang.foreign.MemorySegment

/** `count` structures one after another, for shaders by [[address]] and [[output]], for indirect draws and for copies */
final class VulkanBuffer[T](label: String, val count: Int, val memory: VulkanMemory = VulkanMemory.Gpu)
                           (using val struct: GpuStruct[T], device: VulkanDevice) extends VulkanResource(label) {
  require(count > 0, s"$label: a buffer of $count elements")

  val elementBytes: Int = struct.kind.size

  val raw: VulkanRawBuffer = scope(new VulkanRawBuffer(label, count.toLong * elementBytes, VulkanBuffer.usage | VulkanStructure.inputUsage, memory))
  scope.closeOnFailure(device.addresses.add(raw.address, raw.bytes, this))
  scope.onClose(device.addresses.remove(raw.address))
  made()

  val handle: Long = raw.handle

  /** null for [[VulkanMemory.Gpu]]; good until the buffer is freed, and not checked in a segment that is kept unless validation is on */
  def mapped: MemorySegment | Null = raw.mapped

  val address: GpuAddress[T] = GpuAddress(raw.address)

  val output: GpuOutput[T] = GpuOutput(raw.address)

  val all: VulkanSlice[T] = VulkanSlice(this, 0, count)

  def slice(first: Int, count: Int): VulkanSlice[T] = VulkanSlice(this, first, count)

  override def allocatedBytes: Long = raw.allocatedBytes

  override def shape: String = s"$count of ${struct.kind.glsl}, $elementBytes bytes each, $memory"
}


object VulkanBuffer {
  private inline val usage = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT | VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT |
    VK_BUFFER_USAGE_TRANSFER_SRC_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT
}
