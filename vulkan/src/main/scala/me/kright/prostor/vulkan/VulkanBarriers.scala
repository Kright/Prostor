package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.StructPart.copyInto
import org.lwjgl.vulkan.VK10.{VK_IMAGE_LAYOUT_UNDEFINED, VK_QUEUE_FAMILY_IGNORED}
import org.lwjgl.vulkan.VK13.*
import org.lwjgl.vulkan.{VkCommandBuffer, VkDependencyInfo, VkImageMemoryBarrier2, VkImageSubresourceRange, VkMemoryBarrier2}

/** Gathers barriers and records them by one command, without allocation; one thread at a time. */
private[vulkan] final class VulkanBarriers(commands: VkCommandBuffer) extends AutoCloseable {
  private val scope = new CloseableScope
  private val ofMemory = scope(VkMemoryBarrier2.calloc(1))
  private val memoryBarrier = ofMemory.get(0).sType$Default()
  private val ofImages = scope(new StructArray[VkImageMemoryBarrier2, VkImageMemoryBarrier2.Buffer](VkImageMemoryBarrier2.calloc(_)))
  private val range = scope(VkImageSubresourceRange.calloc())
  private val dependency = scope(VkDependencyInfo.calloc()).sType$Default()
  private var hasMemory = false
  private var recorded = 0

  /** Over all memory; stages and accesses are `VK_PIPELINE_STAGE_2_…` and `VK_ACCESS_2_…`. Several before one [[flush]] become one that
   * waits for all they name. */
  def memory(fromStage: Long, fromAccess: Long, toStage: Long, toAccess: Long): Unit = {
    memoryBarrier
      .srcStageMask(memoryBarrier.srcStageMask() | fromStage)
      .srcAccessMask(memoryBarrier.srcAccessMask() | fromAccess)
      .dstStageMask(memoryBarrier.dstStageMask() | toStage)
      .dstAccessMask(memoryBarrier.dstAccessMask() | toAccess)
    hasMemory = true
  }

  /** @param from null for parts nothing was ever in */
  def image(image: VulkanImage, firstMip: Int, mipCount: Int, firstLayer: Int, layerCount: Int,
            from: VulkanImageUse | Null, to: VulkanImageUse): Unit = {
    val barrier = ofImages.next().sType$Default()
      .srcStageMask(if (from == null) VK_PIPELINE_STAGE_2_NONE else from.stages)
      .srcAccessMask(if (from == null) VK_ACCESS_2_NONE else from.access)
      .oldLayout(if (from == null) VK_IMAGE_LAYOUT_UNDEFINED else from.layout)
      .dstStageMask(to.stages)
      .dstAccessMask(to.access)
      .newLayout(to.layout)
      .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
      .dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
      .image(image.handle)
    range.set(image.aspect, firstMip, mipCount, firstLayer, layerCount).copyInto(barrier, VkImageMemoryBarrier2.SUBRESOURCERANGE)
  }

  /** to be called before the commands that need them; nothing if none were gathered */
  def flush(): Unit = {
    if (!hasMemory && ofImages.size == 0) return

    recorded += ofImages.size + (if (hasMemory) 1 else 0)
    dependency.pMemoryBarriers(if (hasMemory) ofMemory else null).pImageMemoryBarriers(ofImages.filled)
    vkCmdPipelineBarrier2(commands, dependency)
    forget()
  }

  /** how many there were since the last call: one for each part of an image, one for all memory a [[flush]] */
  def takeCount(): Int = {
    val count = recorded
    recorded = 0
    count
  }

  /** for another list: what a dropped one has gathered and not recorded is not for it */
  def clear(): Unit = {
    forget()
    recorded = 0
  }

  override def close(): Unit = scope.close()

  private def forget(): Unit = {
    memoryBarrier.srcStageMask(0).srcAccessMask(0).dstStageMask(0).dstAccessMask(0)
    hasMemory = false
    ofImages.clear()
  }
}
