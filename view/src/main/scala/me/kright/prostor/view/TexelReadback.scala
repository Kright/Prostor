package me.kright.prostor.view

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.vulkan.*
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.vkCmdCopyImage
import org.lwjgl.vulkan.VkImageCopy

import scala.util.Using

/** One texel of an image on its way to the CPU. It goes through an image of its size, for a list reads whole views only. */
private[view] final class TexelReadback(list: VulkanCommandList, label: String, from: VulkanImage, x: Int, y: Int, layer: Int)
                                        (using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val format = from.info.format
  private val texel = scope.addOrCloseScope(new VulkanImage(VulkanImageInfo(s"$label/texel", format, width = 1, height = 1)))
  val readback: VulkanReadback = scope.addOrCloseScope(new VulkanReadback(label, format.blockBytes))

  scope.closeOnFailure {
    list.use(from.whole, VulkanImageUse.CopySource)
    list.use(texel.whole, VulkanImageUse.CopyDestination)
    copy()
    list.read(texel.whole, readback)
  }

  override def close(): Unit = scope.close()

  private def copy(): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val region = VkImageCopy.calloc(1, stack)
    region.srcSubresource().set(from.aspect, 0, layer, 1)
    region.srcOffset().set(x, y, 0)
    region.dstSubresource().set(texel.aspect, 0, 0, 1)
    region.extent().set(1, 1, 1)
    vkCmdCopyImage(list.vk, from.handle, VulkanImageUse.CopySource.layout, texel.handle, VulkanImageUse.CopyDestination.layout, region)
  }
}
