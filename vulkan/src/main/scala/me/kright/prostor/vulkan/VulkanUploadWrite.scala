package me.kright.prostor.vulkan

import java.lang.foreign.MemorySegment

/** One write in progress: a place in the staging memory, to be filled, and where it goes. [[VulkanUploads]] uses the object again. */
final class VulkanUploadWrite {
  private[vulkan] var from: VulkanRawBuffer | Null = null
  private[vulkan] var fromByte = 0L
  private[vulkan] var toBuffer: VulkanBufferPart | Null = null
  /** where it is not [[toBuffer]]: a rectangle of one mip of one layer */
  private[vulkan] var toImage: VulkanImage | Null = null
  private[vulkan] var mip = 0
  private[vulkan] var layer = 0
  private[vulkan] var x = 0
  private[vulkan] var y = 0
  private[vulkan] var width = 0
  private[vulkan] var height = 0
  private[vulkan] var byteCount = 0L
  /** by the clock of [[VulkanLifetimes]] */
  private[vulkan] var begunAt = 0L
  /** where the ring goes on after it, counted without end; -1 for memory outside the ring */
  private[vulkan] var ringEnd = -1L
  private[vulkan] var isFilling = false
  /** when it is not filled any more, the submit after which its place is free */
  private[vulkan] var freeAfter = VulkanTicket.done

  private[vulkan] def target: VulkanResource = {
    val part = toBuffer
    if (part == null) toImage.nn else part.buffer
  }

  def segment: MemorySegment = from.nn.mapped.nn

  /** where to write in [[segment]] */
  def offset: Long = fromByte

  def bytes: Long = byteCount

  /** the bytes to write alone, with what was there before */
  def part: MemorySegment = segment.asSlice(offset, bytes)
}
