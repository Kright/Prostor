package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** what the next bracket of a list, or the one that is open, reads and writes, as its caller has said */
private[vulkan] final class VulkanDeclared {
  val reads = ArrayBuffer[VulkanBuffer[?]]()
  val writes = ArrayBuffer[VulkanBuffer[?]]()
  val images = ArrayBuffer[VulkanImageView]()
  /** the one that is open; null outside a pass */
  var pass: VulkanRenderPass | Null = null

  def isEmpty: Boolean = reads.isEmpty && writes.isEmpty && images.isEmpty

  def isRead(buffer: VulkanBuffer[?]): Boolean = isIn(reads, buffer) || isIn(writes, buffer)

  def isWritten(buffer: VulkanBuffer[?]): Boolean = isIn(writes, buffer)

  /** the declared view that has a part of `view`; null for none */
  def writtenPartOf(view: VulkanImageView): VulkanImageView | Null = {
    var i = 0
    while (i < images.length) {
      if (images(i).overlaps(view)) return images(i)
      i += 1
    }
    null
  }

  /** the view the pass draws into that has a part of `view`; null for none */
  def drawnPartOf(view: VulkanImageView): VulkanImageView | Null = {
    val open = pass
    if (open == null) null else open.writtenPartOf(view)
  }

  def clear(): Unit = {
    reads.clear()
    writes.clear()
    images.clear()
    pass = null
  }

  private def isIn(buffers: ArrayBuffer[VulkanBuffer[?]], buffer: VulkanBuffer[?]): Boolean = {
    var i = 0
    while (i < buffers.length) {
      if (buffers(i) eq buffer) return true
      i += 1
    }
    false
  }
}
