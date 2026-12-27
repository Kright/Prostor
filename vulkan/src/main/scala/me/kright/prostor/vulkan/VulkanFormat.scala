package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceFormatProperties2
import org.lwjgl.vulkan.{VkFormatProperties2, VkFormatProperties3, VkImageFormatProperties}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** @param blockBytes of a block of `blockSide` × `blockSide` texels, one texel but for the compressed formats
 * @param depth      drawn into as depth
 * @param srgb       encoded, and a sampler makes light of it */
enum VulkanFormat(val vk: Int, val channels: Int, val blockBytes: Int, val blockSide: Int = 1, val depth: Boolean = false, val srgb: Boolean = false) derives CanEqual {
  case R8 extends VulkanFormat(VK_FORMAT_R8_UNORM, channels = 1, 1)
  case Rg8 extends VulkanFormat(VK_FORMAT_R8G8_UNORM, channels = 2, 2)
  case Rgba8 extends VulkanFormat(VK_FORMAT_R8G8B8A8_UNORM, channels = 4, 4)
  case Rgba8Srgb extends VulkanFormat(VK_FORMAT_R8G8B8A8_SRGB, channels = 4, 4, srgb = true)
  /** of the images of a window on a desktop */
  case Bgra8 extends VulkanFormat(VK_FORMAT_B8G8R8A8_UNORM, channels = 4, 4)
  /** red in the lowest bits, `VK_FORMAT_A2B10G10R10_UNORM_PACK32` */
  case Rgb10A2 extends VulkanFormat(VK_FORMAT_A2B10G10R10_UNORM_PACK32, channels = 4, 4)
  /** blue there; the other of the two that a window may have */
  case Bgr10A2 extends VulkanFormat(VK_FORMAT_A2R10G10B10_UNORM_PACK32, channels = 4, 4)
  case R16Float extends VulkanFormat(VK_FORMAT_R16_SFLOAT, channels = 1, 2)
  case Rg16Float extends VulkanFormat(VK_FORMAT_R16G16_SFLOAT, channels = 2, 4)
  case Rgba16Float extends VulkanFormat(VK_FORMAT_R16G16B16A16_SFLOAT, channels = 4, 8)
  case R32Float extends VulkanFormat(VK_FORMAT_R32_SFLOAT, channels = 1, 4)
  case Rgba32Float extends VulkanFormat(VK_FORMAT_R32G32B32A32_SFLOAT, channels = 4, 16)
  case B10G11R11Float extends VulkanFormat(VK_FORMAT_B10G11R11_UFLOAT_PACK32, channels = 3, 4)
  /** from 0 to 1 in 65 535 steps */
  case D16 extends VulkanFormat(VK_FORMAT_D16_UNORM, channels = 1, 2, depth = true)
  case D32Float extends VulkanFormat(VK_FORMAT_D32_SFLOAT, channels = 1, 4, depth = true)
  /** with the bit of alpha */
  case Bc1 extends VulkanFormat(VK_FORMAT_BC1_RGBA_UNORM_BLOCK, channels = 4, 8, blockSide = 4)
  case Bc1Srgb extends VulkanFormat(VK_FORMAT_BC1_RGBA_SRGB_BLOCK, channels = 4, 8, blockSide = 4, srgb = true)
  case Bc2 extends VulkanFormat(VK_FORMAT_BC2_UNORM_BLOCK, channels = 4, 16, blockSide = 4)
  case Bc2Srgb extends VulkanFormat(VK_FORMAT_BC2_SRGB_BLOCK, channels = 4, 16, blockSide = 4, srgb = true)
  case Bc3 extends VulkanFormat(VK_FORMAT_BC3_UNORM_BLOCK, channels = 4, 16, blockSide = 4)
  case Bc3Srgb extends VulkanFormat(VK_FORMAT_BC3_SRGB_BLOCK, channels = 4, 16, blockSide = 4, srgb = true)
  case Bc5 extends VulkanFormat(VK_FORMAT_BC5_UNORM_BLOCK, channels = 2, 16, blockSide = 4)
  case Bc7 extends VulkanFormat(VK_FORMAT_BC7_UNORM_BLOCK, channels = 4, 16, blockSide = 4)
  case Bc7Srgb extends VulkanFormat(VK_FORMAT_BC7_SRGB_BLOCK, channels = 4, 16, blockSide = 4, srgb = true)

  def isCompressed: Boolean = blockSide > 1

  /** of one level, its rows without gaps */
  def byteSize(width: Int, height: Int): Long =
    Math.ceilDiv(width, blockSide).toLong * Math.ceilDiv(height, blockSide) * blockBytes

  /** the same bytes mean a texel or a block in both: such images are copied into each other and seen through views of each other */
  def hasTexelsOf(other: VulkanFormat): Boolean =
    this == other || (blockBytes == other.blockBytes && blockSide == other.blockSide && !depth && !other.depth)

  /** The numbers of samples that passes draw into images of this format with, blended if it is a colour; empty if there are none. Asks the driver. */
  def targetSamplesOn(device: VulkanPhysicalDevice): ArraySeq[Int] = {
    val needed = if (depth) VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT else VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT | VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT
    val samples = if ((featuresOn(device) & needed) == needed) samplesOn(device, VulkanImage.usageOf(this, target = true, storage = false)) else 0
    VulkanFormat.countsOf(samples & device.passSamples)
  }

  /** `VK_FORMAT_FEATURE_2_…` of images of this format; asks the driver */
  def featuresOn(device: VulkanPhysicalDevice): Long = Using.resource(MemoryStack.stackPush()) { stack =>
    val found = VkFormatProperties3.calloc(stack).sType$Default()
    vkGetPhysicalDeviceFormatProperties2(device.vk, vk, VkFormatProperties2.calloc(stack).sType$Default().pNext(found))
    found.optimalTilingFeatures()
  }

  private def samplesOn(device: VulkanPhysicalDevice, usage: Int): Int = Using.resource(MemoryStack.stackPush()) { stack =>
    val can = VkImageFormatProperties.malloc(stack)
    val result = vkGetPhysicalDeviceImageFormatProperties(device.vk, vk, VK_IMAGE_TYPE_2D, VK_IMAGE_TILING_OPTIMAL, usage, 0, can)
    if (result == VK_ERROR_FORMAT_NOT_SUPPORTED) 0
    else {
      VulkanCall.check(result, "vkGetPhysicalDeviceImageFormatProperties")
      can.sampleCounts()
    }
  }
}


object VulkanFormat {
  /** @param bits `VK_SAMPLE_COUNT_…` */
  private[vulkan] def countsOf(bits: Int): ArraySeq[Int] = ArraySeq.tabulate(7)(1 << _).filter(count => (bits & count) != 0)
}
