package me.kright.prostor.vulkan

final case class VulkanSlice[T](buffer: VulkanBuffer[T], first: Int, count: Int) extends VulkanBufferPart {
  VulkanBufferPart.requireInside(buffer.label, first, count, buffer.count)

  override def raw: VulkanRawBuffer = buffer.raw

  override def firstByte: Long = first.toLong * buffer.elementBytes

  override def bytes: Long = count.toLong * buffer.elementBytes
}
