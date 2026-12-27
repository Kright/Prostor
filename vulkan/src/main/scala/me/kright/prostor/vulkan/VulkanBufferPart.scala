package me.kright.prostor.vulkan

/** bytes of a buffer: what copies take */
trait VulkanBufferPart {
  def buffer: VulkanResource
  def raw: VulkanRawBuffer
  def firstByte: Long
  def bytes: Long
}


object VulkanBufferPart {
  private[vulkan] def requireInside(label: String, first: Int, count: Int, size: Int): Unit = {
    inlineRequire(first >= 0 && count > 0 && first <= size - count)(s"$count elements from $first of $label, which has $size")
  }
}
