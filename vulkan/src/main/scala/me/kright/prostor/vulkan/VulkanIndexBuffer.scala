package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.struct.GpuAddress
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT

/** in the memory of the card, filled by uploads */
final class VulkanIndexBuffer(label: String, val indexType: VulkanIndexType, val count: Int)(using device: VulkanDevice) extends VulkanResource(label) {
  require(count > 0, s"$label: a buffer of $count indices")

  val raw: VulkanRawBuffer = {
    val usage = VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT |
      VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT | VulkanStructure.inputUsage
    // whole words, for a shader reads no less
    scope(new VulkanRawBuffer(label, (count.toLong * indexType.bytes + 3) / 4 * 4, usage, VulkanMemory.Gpu))
  }
  scope.closeOnFailure(device.addresses.add(raw.address, raw.bytes, this))
  scope.onClose(device.addresses.remove(raw.address))
  made()

  val handle: Long = raw.handle

  /** for shaders that look up the corners of a triangle; of [[VulkanIndexType.UInt16]] each word holds two, the first in its lower half */
  val address: GpuAddress[Int] = GpuAddress(raw.address)

  val all: VulkanIndexSlice = VulkanIndexSlice(this, 0, count, indexType)
  private val wholes = VulkanIndexType.values.map(as => if (as == indexType) all else VulkanIndexSlice(this, 0, countOf(as), as))

  def slice(first: Int, count: Int, as: VulkanIndexType = indexType): VulkanIndexSlice = VulkanIndexSlice(this, first, count, as)

  /** all its bytes as indices of one width: a buffer may hold both, each mesh its own */
  def whole(as: VulkanIndexType): VulkanIndexSlice = wholes(as.ordinal)

  /** how many of another width there is room for */
  def countOf(as: VulkanIndexType): Int = if (as == indexType) count else Math.min(raw.bytes / as.bytes, Int.MaxValue).toInt

  override def allocatedBytes: Long = raw.allocatedBytes

  override def shape: String = s"$count indices of $indexType"
}
