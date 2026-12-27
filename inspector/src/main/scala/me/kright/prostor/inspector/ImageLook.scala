package me.kright.prostor.inspector

import me.kright.prostor.vulkan.struct.GpuHandle
import me.kright.prostor.vulkan.{VulkanFormat, VulkanImage}

/** How the texels of an image become a picture: which of the ranges it is shown by, and in what unit.
 *
 * @param scaleOf what cd/m² are multiplied by in the texels of an image; 0 when it holds something else */
private[inspector] final class ImageLook(scaleOf: VulkanImage => Double) {
  val numbers: ImageRange = new ImageRange("number", least = -1e9, 0.0, 1.0)
  val luminance: ImageRange = new ImageRange("cd/m²", least = 0.0, 0.0, 10000.0)
  val distance: ImageRange = new ImageRange("m", least = 1e-3, 0.1, 1000.0)
  /** of ImGui, in metres */
  val near: Array[Float] = Array(0.1f)

  /** @param isRaw the numbers of the texels and not cd/m² or metres */
  def rangeOf(image: VulkanImage, isRaw: Boolean): ImageRange =
    if (isRaw) numbers else if (image.info.format.depth) distance else if (scaleOf(image) > 0.0) luminance else numbers

  /** from what is stored to the unit of the range; for a depth the distance of the near plane */
  def factorOf(image: VulkanImage, range: ImageRange): Float =
    if (range eq distance) near(0) else if (range eq luminance) (1.0 / scaleOf(image)).toFloat else 1f

  /** without the picture */
  def pushOf(image: VulkanImage, mip: Int, layer: Int, left: Int, top: Int, width: Int, height: Int, isRaw: Boolean = false, taps: Int = 1): ImagePush = {
    val range = rangeOf(image, isRaw)
    val kind =
      if (range eq distance) ImagePainter.distance
      else if (ImageLook.isEncoded(image.info.format)) ImagePainter.encoded
      else ImagePainter.linear
    ImagePush(GpuHandle(0), mip, layer, left, top, width, height, kind, range.from.toFloat, range.to.toFloat, factorOf(image, range),
      image.info.format.channels, if (range.isAutomatic && !isRaw && ImageLook.isOpen(image.info.format)) 1 else 0, taps)
  }
}


private object ImageLook {
  /** light as it is and numbers without an end, more than a display shows; every format is named, so that a new one is thought of */
  private def isOpen(format: VulkanFormat): Boolean = format match {
    case VulkanFormat.R16Float | VulkanFormat.Rg16Float | VulkanFormat.Rgba16Float | VulkanFormat.R32Float | VulkanFormat.Rgba32Float | VulkanFormat.B10G11R11Float => true
    case VulkanFormat.D16 | VulkanFormat.D32Float => true
    case VulkanFormat.R8 | VulkanFormat.Rg8 | VulkanFormat.Rgba8 | VulkanFormat.Bgra8 | VulkanFormat.Rgb10A2 | VulkanFormat.Bgr10A2 => false
    case VulkanFormat.Bc1 | VulkanFormat.Bc2 | VulkanFormat.Bc3 | VulkanFormat.Bc5 | VulkanFormat.Bc7 => false
    case VulkanFormat.Rgba8Srgb | VulkanFormat.Bc1Srgb | VulkanFormat.Bc2Srgb | VulkanFormat.Bc3Srgb | VulkanFormat.Bc7Srgb => false
  }

  /** colours of a display and numbers: what the sampler does not turn into light */
  private def isEncoded(format: VulkanFormat): Boolean = format.depth || !format.srgb && !isOpen(format)
}
