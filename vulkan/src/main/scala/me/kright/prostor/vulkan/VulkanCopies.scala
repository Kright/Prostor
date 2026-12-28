package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.StructPart.copyInto
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*

/** Records copies, blits and clears without allocation. The caller has checked them and flushed the barriers: images are in
 * [[VulkanImageUse.CopySource]] and [[VulkanImageUse.CopyDestination]]. */
private[vulkan] final class VulkanCopies(commands: VkCommandBuffer) extends AutoCloseable {
  private val scope = new CloseableScope
  private val ofBuffers = scope(VkBufferCopy.calloc(1))
  private val ofBufferAndImage = scope(new StructArray[VkBufferImageCopy, VkBufferImageCopy.Buffer](VkBufferImageCopy.calloc(_)))
  private val ofImages = scope(new StructArray[VkImageCopy, VkImageCopy.Buffer](VkImageCopy.calloc(_)))
  private val ofBlit = scope(VkImageBlit.calloc(1))
  private val blitRegion = ofBlit.get(0)
  private val part = scope(VkImageSubresourceLayers.calloc())
  private val extent = scope(VkExtent3D.calloc())
  private val offset = scope(VkOffset3D.calloc())
  private val blitFromEnd = ofBlit.srcOffsets(1)
  private val blitToEnd = ofBlit.dstOffsets(1)

  def buffer(from: VulkanRawBuffer, fromByte: Long, to: VulkanRawBuffer, toByte: Long, bytes: Long): Unit = {
    ofBuffers.srcOffset(fromByte).dstOffset(toByte).size(bytes)
    vkCmdCopyBuffer(commands, from.handle, to.handle, ofBuffers)
  }

  def zeros(to: VulkanRawBuffer, toByte: Long, bytes: Long): Unit = vkCmdFillBuffer(commands, to.handle, toByte, bytes, 0)

  /** its rows without gaps */
  def bufferToImage(write: VulkanUploadWrite, to: VulkanImage): Unit = {
    ofBufferAndImage.clear()
    addBufferAndImage(write.fromByte, to, write.mip, write.layer, layerCount = 1, write.x, write.y, write.width, write.height)
    vkCmdCopyBufferToImage(commands, write.from.nn.handle, to.handle, VulkanImageUse.CopyDestination.layout, ofBufferAndImage.filled)
  }

  /** mip after mip, in each layer after layer, without gaps */
  def imageToBuffer(from: VulkanImageView, to: VulkanRawBuffer): Unit = {
    ofBufferAndImage.clear()
    var toByte = 0L
    var mip = from.firstMip
    while (mip < from.firstMip + from.mipCount) {
      addBufferAndImage(toByte, from.image, mip, from.firstLayer, from.layerCount, x = 0, y = 0, from.image.info.widthAt(mip), from.image.info.heightAt(mip))
      toByte += from.image.levelBytes(mip) * from.layerCount
      mip += 1
    }
    vkCmdCopyImageToBuffer(commands, from.image.handle, VulkanImageUse.CopySource.layout, to.handle, ofBufferAndImage.filled)
  }

  def image(from: VulkanImageView, to: VulkanImageView): Unit = {
    ofImages.clear()
    var i = 0
    while (i < from.mipCount) {
      val region = ofImages.next()
      partOf(from.image, from.firstMip + i, from.firstLayer, from.layerCount).copyInto(region, VkImageCopy.SRCSUBRESOURCE)
      partOf(to.image, to.firstMip + i, to.firstLayer, to.layerCount).copyInto(region, VkImageCopy.DSTSUBRESOURCE)
      offset.set(0, 0, 0)
      offset.copyInto(region, VkImageCopy.SRCOFFSET)
      offset.copyInto(region, VkImageCopy.DSTOFFSET)
      extentOf(from.image, from.firstMip + i).copyInto(region, VkImageCopy.EXTENT)
      i += 1
    }
    vkCmdCopyImage(commands,
      from.image.handle, VulkanImageUse.CopySource.layout,
      to.image.handle, VulkanImageUse.CopyDestination.layout,
      ofImages.filled)
  }

  /** [[image]] for rectangles of one mip */
  def rectangles(from: VulkanImageView, to: VulkanImageView, all: VulkanCopyRectangles, fromUse: VulkanImageUse, toUse: VulkanImageUse): Unit = {
    ofImages.clear()
    var i = 0
    while (i < all.size) {
      val region = ofImages.next()
      partOf(from.image, from.firstMip, from.firstLayer, from.layerCount).copyInto(region, VkImageCopy.SRCSUBRESOURCE)
      partOf(to.image, to.firstMip, to.firstLayer, to.layerCount).copyInto(region, VkImageCopy.DSTSUBRESOURCE)
      offset.set(all.fromX(i), all.fromY(i), 0).copyInto(region, VkImageCopy.SRCOFFSET)
      offset.set(all.toX(i), all.toY(i), 0).copyInto(region, VkImageCopy.DSTOFFSET)
      extent.set(all.width(i), all.height(i), 1).copyInto(region, VkImageCopy.EXTENT)
      i += 1
    }
    vkCmdCopyImage(commands, from.image.handle, fromUse.layout, to.image.handle, toUse.layout, ofImages.filled)
  }

  def blit(from: VulkanImageView, to: VulkanImageView, linear: Boolean): Unit = {
    partOf(from.image, from.firstMip, from.firstLayer, from.layerCount).copyInto(blitRegion, VkImageBlit.SRCSUBRESOURCE)
    partOf(to.image, to.firstMip, to.firstLayer, to.layerCount).copyInto(blitRegion, VkImageBlit.DSTSUBRESOURCE)
    blitFromEnd.set(from.width, from.height, 1)
    blitToEnd.set(to.width, to.height, 1)
    vkCmdBlitImage(commands,
      from.image.handle, VulkanImageUse.CopySource.layout,
      to.image.handle, VulkanImageUse.CopyDestination.layout,
      ofBlit, if (linear) VK_FILTER_LINEAR else VK_FILTER_NEAREST)
  }

  override def close(): Unit = scope.close()

  private def addBufferAndImage(byte: Long, image: VulkanImage, mip: Int, firstLayer: Int, layerCount: Int, x: Int, y: Int, width: Int, height: Int): Unit = {
    val region = ofBufferAndImage.next().bufferOffset(byte)
    partOf(image, mip, firstLayer, layerCount).copyInto(region, VkBufferImageCopy.IMAGESUBRESOURCE)
    offset.set(x, y, 0).copyInto(region, VkBufferImageCopy.IMAGEOFFSET)
    extent.set(width, height, 1).copyInto(region, VkBufferImageCopy.IMAGEEXTENT)
  }

  private def partOf(image: VulkanImage, mip: Int, firstLayer: Int, layerCount: Int): VkImageSubresourceLayers =
    part.set(image.aspect, mip, firstLayer, layerCount)

  private def extentOf(image: VulkanImage, mip: Int): VkExtent3D = extent.set(image.info.widthAt(mip), image.info.heightAt(mip), 1)
}
