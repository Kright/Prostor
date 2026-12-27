package me.kright.prostor.vulkan

/** @param first     counts indices of `indexType`
 * @param indexType may be another one than that of the buffer, which may hold both: [[VulkanIndexBuffer.whole]] */
final case class VulkanIndexSlice(buffer: VulkanIndexBuffer, first: Int, count: Int, indexType: VulkanIndexType) extends VulkanBufferPart {
  VulkanBufferPart.requireInside(buffer.label, first, count, buffer.countOf(indexType))

  override def raw: VulkanRawBuffer = buffer.raw

  override def firstByte: Long = first.toLong * indexType.bytes

  override def bytes: Long = count.toLong * indexType.bytes
}
