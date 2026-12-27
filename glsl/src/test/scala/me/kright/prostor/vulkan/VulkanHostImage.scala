package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import org.lwjgl.system.{MemoryStack, MemoryUtil}
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.vkCmdPipelineBarrier2

import scala.util.Using

/** Layers of `Rgba8`, made and read by plain calls of LWJGL.
 *
 * @param rest where the program keeps it between its own commands
 * @param usage `VK_IMAGE_USAGE_…` beside those of its own copies */
final class VulkanHostImage(host: VulkanHostDevice, val size: Int, val layers: Int, rest: VulkanImageUse, usage: Int) extends AutoCloseable {
  private val scope = new CloseableScope
  private val vk = host.vk
  private val layerBytes = size * size * 4

  val handle: Long = VulkanCall.handle("vkCreateImage") { (stack, made) =>
    val info = VkImageCreateInfo.calloc(stack).sType$Default()
      .imageType(VK_IMAGE_TYPE_2D)
      .format(VK_FORMAT_R8G8B8A8_UNORM)
      .mipLevels(1)
      .arrayLayers(layers)
      .samples(VK_SAMPLE_COUNT_1_BIT)
      .usage(usage | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT)
    info.extent().set(size, size, 1)
    vkCreateImage(vk, info, null, made)
  }
  scope.onClose(vkDestroyImage(vk, handle, null))
  Using.resource(MemoryStack.stackPush()) { stack =>
    val needs = VkMemoryRequirements.calloc(stack)
    vkGetImageMemoryRequirements(vk, handle, needs)
    val memory = host.allocate(needs, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)
    scope.onClose(vkFreeMemory(vk, memory, null))
    VulkanCall.check(vkBindImageMemory(vk, handle, memory, 0), "vkBindImageMemory")
  }

  /** the first use of the image: one colour over all layers, left in `rest` */
  def fill(red: Float, green: Float, blue: Float): Unit = host.run { (commands, stack) =>
    move(commands, stack, null, VulkanImageUse.CopyDestination)
    val color = VkClearColorValue.calloc(stack).float32(0, red).float32(1, green).float32(2, blue).float32(3, 1f)
    vkCmdClearColorImage(commands, handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, color, all(stack))
    move(commands, stack, VulkanImageUse.CopyDestination, rest)
  }

  /** each layer; the image is found in `rest` and left there */
  def read(): Seq[VulkanTestPixels] = withBuffer { (buffer, memory) =>
    host.run { (commands, stack) =>
      if (rest != VulkanImageUse.CopySource) move(commands, stack, rest, VulkanImageUse.CopySource)
      val copy = VkBufferImageCopy.calloc(1, stack)
      copy.imageSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, layers)
      copy.imageExtent().set(size, size, 1)
      vkCmdCopyImageToBuffer(commands, handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, buffer, copy)
      if (rest != VulkanImageUse.CopySource) move(commands, stack, VulkanImageUse.CopySource, rest)
    }
    Using.resource(MemoryStack.stackPush()) { stack =>
      val mapped = stack.mallocPointer(1)
      VulkanCall.check(vkMapMemory(vk, memory, 0, VK_WHOLE_SIZE, 0, mapped), "vkMapMemory")
      val bytes = MemoryUtil.memByteBuffer(mapped.get(0), layers * layerBytes)
      Seq.fill(layers) {
        val ofLayer = new Array[Byte](layerBytes)
        bytes.get(ofLayer)
        new VulkanTestPixels(size, size, ofLayer)
      }
    }
  }

  override def close(): Unit = scope.close()

  private def withBuffer[T](body: (Long, Long) => T): T = {
    val buffer = VulkanCall.handle("vkCreateBuffer") { (stack, made) =>
      vkCreateBuffer(vk, VkBufferCreateInfo.calloc(stack).sType$Default().size(layers * layerBytes).usage(VK_BUFFER_USAGE_TRANSFER_DST_BIT), null, made)
    }
    val memory = Using.resource(MemoryStack.stackPush()) { stack =>
      val needs = VkMemoryRequirements.calloc(stack)
      vkGetBufferMemoryRequirements(vk, buffer, needs)
      host.allocate(needs, VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)
    }
    VulkanCall.check(vkBindBufferMemory(vk, buffer, memory, 0), "vkBindBufferMemory")
    try body(buffer, memory) finally {
      vkDestroyBuffer(vk, buffer, null)
      vkFreeMemory(vk, memory, null)
    }
  }

  private def move(commands: VkCommandBuffer, stack: MemoryStack, from: VulkanImageUse | Null, to: VulkanImageUse): Unit = {
    val barrier = VkImageMemoryBarrier2.calloc(1, stack).sType$Default()
      .dstStageMask(to.stages).dstAccessMask(to.access).newLayout(to.layout)
      .image(handle)
      .subresourceRange(all(stack))
    if (from != null) barrier.srcStageMask(from.stages).srcAccessMask(from.access).oldLayout(from.layout)
    vkCmdPipelineBarrier2(commands, VkDependencyInfo.calloc(stack).sType$Default().pImageMemoryBarriers(barrier))
  }

  private def all(stack: MemoryStack): VkImageSubresourceRange =
    VkImageSubresourceRange.calloc(stack).set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, layers)
}
