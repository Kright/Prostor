package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.vma.Vma.*
import org.lwjgl.util.vma.{VmaAllocationCreateInfo, VmaAllocationInfo}
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.VK_FORMAT_FEATURE_2_STORAGE_WRITE_WITHOUT_FORMAT_BIT

import scala.util.Using

/** A picture in the memory of the card. Between command lists it is in [[rest]], a new one too: the next uploads bring it there. Another
 * size is another image.
 *
 * @param rest the use every list finds it in and leaves it in */
final class VulkanImage private[vulkan](val info: VulkanImageInfo, val rest: VulkanImageUse, foreign: Long = VK_NULL_HANDLE)
                                        (using VulkanDevice) extends VulkanResource(info.label) {
  def this(info: VulkanImageInfo)(using VulkanDevice) = this(info, rest = VulkanImageUse.Sampled)

  /** 1 for an image that is no array */
  val arrayLayers: Int = Math.max(info.layers, 1)

  val aspect: Int = if (info.format.depth) VK_IMAGE_ASPECT_DEPTH_BIT else VK_IMAGE_ASPECT_COLOR_BIT

  /** flags `VK_IMAGE_USAGE_…` */
  val usage: Int = VulkanImage.usageOf(info.format, info.target, info.storage)

  /** what the device can do with the format, `VK_FORMAT_FEATURE_2_…` */
  val features: Long = info.format.featuresOn(device.physical)

  private val flags = if (info.viewFormats.isEmpty) 0 else VK_IMAGE_CREATE_MUTABLE_FORMAT_BIT
  private val isForeign = foreign != VK_NULL_HANDLE
  if (!isForeign) requireSupported()

  private val placed: (handle: Long, allocation: Long, bytes: Long, strayedBytes: Long) = if (isForeign) (foreign, VK_NULL_HANDLE, 0L, 0L) else create()
  val handle: Long = placed.handle
  /** 0 for a foreign image */
  val allocation: Long = placed.allocation
  if (!isForeign) scope.onClose {
    vmaDestroyImage(device.allocator.handle, handle, allocation)
    device.allocator.strayedFreed(placed.strayedBytes)
  }
  scope.closeOnFailure {
    device.names.set(VK_OBJECT_TYPE_IMAGE, handle, label)
    if (!isForeign) vmaSetAllocationName(device.allocator.handle, allocation, label)
  }

  /** by [[part]]: something was written there by what is submitted, or by an upload that goes before the next submit */
  private[vulkan] val stored = Array.fill(info.mipLevels * arrayLayers)(isForeign)

  val whole: VulkanImageView = scope.closeOnFailure(view())
  if (!isForeign) scope.closeOnFailure(device.uploads.bringToRest(this))
  made()

  override def allocatedBytes: Long = placed.bytes

  /** made once by who owns the image, not every frame */
  def view(mips: Range = 0 until info.mipLevels,
           layers: Range = 0 until arrayLayers,
           format: VulkanFormat = info.format): VulkanImageView = synchronized {
    if (isClosed) throw new IllegalStateException(s"a view of $label, which is closed")
    require(mips.nonEmpty && mips.step == 1 && mips.head >= 0 && mips.last < info.mipLevels, s"$mips of $label, which has ${info.mipLevels} mips")
    require(layers.nonEmpty && layers.step == 1 && layers.head >= 0 && layers.last < arrayLayers, s"$layers of $label, which has $arrayLayers layers")
    require(format == info.format || info.viewFormats.contains(format), s"a view of $label as $format, which is not among its viewFormats")

    val view = new VulkanImageView(this, mips, layers, format, addView(mips, layers, format, isArray = info.layers > 0))
    device.names.set(VK_OBJECT_TYPE_IMAGE_VIEW, view.handle, view.toString)
    view
  }

  /** a `VkImageView` freed with the image */
  private[vulkan] def addView(mips: Range, layers: Range, format: VulkanFormat, isArray: Boolean): Long = {
    val view = createView(mips, layers, format, isArray)
    scope.onClose(vkDestroyImageView(device.vk, view, null))
    view
  }

  override def shape: String = {
    val layered = if (info.layers > 0) s"x${info.layers}" else ""
    val mips = if (info.mipLevels > 1) s", ${info.mipLevels} mips" else ""
    val samples = if (info.samples > 1) s", ${info.samples} samples" else ""
    s"${info.width}x${info.height}$layered ${info.format}$mips$samples"
  }

  /** of one layer of the mip, one sample a texel */
  def levelBytes(mip: Int): Long = info.format.byteSize(info.widthAt(mip), info.heightAt(mip))

  /** whether compute writes it through a view of this format */
  private[vulkan] def isStorage(format: VulkanFormat): Boolean =
    info.storage && (format.featuresOn(device.physical) & VK_FORMAT_FEATURE_2_STORAGE_WRITE_WITHOUT_FORMAT_BIT) != 0

  /** the number of a mip of a layer among all of the image */
  private[vulkan] inline def part(mip: Int, layer: Int): Int = mip * arrayLayers + layer

  private def requireSupported(): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    if (info.format.isCompressed && !device.has(VulkanFeature.TextureCompressionBc)) {
      throw new VulkanException(s"$label: $device has no images of ${info.format}, ask device.has(VulkanFeature.TextureCompressionBc) first")
    }
    if (info.storage && (features & VK_FORMAT_FEATURE_2_STORAGE_WRITE_WITHOUT_FORMAT_BIT) == 0) {
      throw new VulkanException(s"$label: $device has no storage images of ${info.format} that are written without a format")
    }

    val can = VkImageFormatProperties.malloc(stack)
    val result = vkGetPhysicalDeviceImageFormatProperties(device.physical.vk,
      info.format.vk, VK_IMAGE_TYPE_2D, VK_IMAGE_TILING_OPTIMAL, usage, flags, can)
    if (result == VK_ERROR_FORMAT_NOT_SUPPORTED) {
      throw new VulkanException(s"$label: $device has no images of ${info.format}${if (info.target) " to draw into" else ""}")
    }
    VulkanCall.check(result, "vkGetPhysicalDeviceImageFormatProperties")
    val largest = can.maxExtent()
    if (info.width > largest.width() || info.height > largest.height() || arrayLayers > can.maxArrayLayers()) {
      throw new VulkanException(s"$label: $shape, and the largest of $device is ${largest.width()}x${largest.height()}x${can.maxArrayLayers()}")
    }
    if (Integer.bitCount(info.samples) != 1 || (can.sampleCounts() & info.samples) == 0) {
      throw new VulkanException(s"$label: $device has no images of ${info.format} with ${info.samples} samples")
    }
  }

  private def create(): (handle: Long, allocation: Long, bytes: Long, strayedBytes: Long) = Using.resource(MemoryStack.stackPush()) { stack =>
    val create = VkImageCreateInfo.calloc(stack).sType$Default()
      .flags(flags)
      .imageType(VK_IMAGE_TYPE_2D)
      .format(info.format.vk)
      .mipLevels(info.mipLevels)
      .arrayLayers(arrayLayers)
      .samples(info.samples)
      .tiling(VK_IMAGE_TILING_OPTIMAL)
      .usage(usage)
      .sharingMode(VK_SHARING_MODE_EXCLUSIVE)
      .initialLayout(VK_IMAGE_LAYOUT_UNDEFINED)
    create.extent().set(info.width, info.height, 1)
    if (info.viewFormats.nonEmpty) {
      // a driver may drop its compression for a view of any format, not for these
      val formats = stack.ints((info.format +: info.viewFormats).map(_.vk)*)
      create.pNext(VkImageFormatListCreateInfo.calloc(stack).sType$Default().pViewFormats(formats))
    }

    val image = stack.mallocLong(1)
    val allocated = stack.mallocPointer(1)
    val memory = VmaAllocationInfo.calloc(stack)
    val place = VmaAllocationCreateInfo.calloc(stack).usage(VMA_MEMORY_USAGE_AUTO)
    // else VMA puts it into the memory of the computer when that of the card is short, and each pass goes over the bus
    if (info.target) place.requiredFlags(VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)
    val result = vmaCreateImage(device.allocator.handle, create, place, image, allocated, memory)
    if (result != VK_SUCCESS) throw new VulkanException(s"$label: $shape was not made, vmaCreateImage: ${VulkanCall.resultName(result)}")
    (image.get(0), allocated.get(0), memory.size(), device.allocator.strayedOf(memory.size(), memory.memoryType()))
  }

  private def createView(mips: Range, layers: Range, format: VulkanFormat, isArray: Boolean): Long = VulkanCall.handle("vkCreateImageView") { (stack, made) =>
    val create = VkImageViewCreateInfo.calloc(stack).sType$Default()
      .image(handle)
      .viewType(if (isArray) VK_IMAGE_VIEW_TYPE_2D_ARRAY else VK_IMAGE_VIEW_TYPE_2D)
      .format(format.vk)
    if (info.grey) create.components().set(VK_COMPONENT_SWIZZLE_R, VK_COMPONENT_SWIZZLE_R, VK_COMPONENT_SWIZZLE_R, VK_COMPONENT_SWIZZLE_ONE)
    create.subresourceRange().set(aspect, mips.head, mips.length, layers.head, layers.length)
    if (info.storage && !isStorage(format)) {
      create.pNext(VkImageViewUsageCreateInfo.calloc(stack).sType$Default().usage(usage & ~VK_IMAGE_USAGE_STORAGE_BIT))
    }
    vkCreateImageView(device.vk, create, null, made)
  }
}


object VulkanImage {
  private[vulkan] def usageOf(format: VulkanFormat, target: Boolean, storage: Boolean): Int = {
    val ofTarget = if (format.depth) VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT else VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT
    VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT |
      (if (target) ofTarget else 0) |
      (if (storage) VK_IMAGE_USAGE_STORAGE_BIT else 0)
  }

  /** An image made by somebody else and freed by them after this one: it arrives in `rest`, with something in it. */
  def foreign(info: VulkanImageInfo, handle: Long, rest: VulkanImageUse)(using VulkanDevice): VulkanImage = new VulkanImage(info, rest, handle)
}
