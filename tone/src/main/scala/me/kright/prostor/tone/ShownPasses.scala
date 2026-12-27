package me.kright.prostor.tone

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The passes of a tone into the images it was given; those of closed images are dropped when another is made. Any thread. */
final class ShownPasses {
  private val passes = new PerImage[VulkanRenderPass](shown => new VulkanRenderPass(s"${shown.label}/tone", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Discard))))

  /** those it has passes into */
  def images: ArraySeq[VulkanImage] = passes.images

  /** `shown` is at `x`, `y` of the picture */
  def into(picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, signal: VulkanSignal): VulkanRenderPass = {
    ShownPasses.requirePart(picture, shown, x, y)
    into(shown, signal)
  }

  /** over the whole of `shown` */
  def into(shown: VulkanImage, signal: VulkanSignal): VulkanRenderPass = {
    ShownPasses.requireHolds(shown, signal)
    passes.of(shown)
  }
}


object ShownPasses {
  // `require` would make an object of its message every frame
  def requireAlike(picture: HdrPicture, shown: VulkanImage): Unit = {
    if (shown.info.width != picture.width || shown.info.height != picture.height || shown.arrayLayers != picture.layers) {
      throw new IllegalArgumentException(s"${picture.label} of ${picture.width}x${picture.height}, layers: ${picture.layers}, is shown in " +
        s"${shown.label} of ${shown.info.width}x${shown.info.height}, layers: ${shown.arrayLayers}: they must be equal")
    }
  }

  private def requirePart(picture: HdrPicture, shown: VulkanImage, x: Int, y: Int): Unit = {
    val isInside = x >= 0 && y >= 0 && x + shown.info.width <= picture.width && y + shown.info.height <= picture.height
    if (!isInside || shown.arrayLayers != picture.layers) {
      throw new IllegalArgumentException(s"${shown.label} of ${shown.info.width}x${shown.info.height}, layers: ${shown.arrayLayers}, shows what is " +
        s"at $x, $y of ${picture.label} of ${picture.width}x${picture.height}, layers: ${picture.layers}: it is not inside")
    }
  }

  private def requireHolds(shown: VulkanImage, signal: VulkanSignal): Unit = {
    val format = shown.info.format
    if (format == VulkanFormat.Rgba8Srgb) {
      throw new IllegalArgumentException(s"${shown.label} is Rgba8Srgb and would encode what is encoded already: make it Rgba8")
    }

    val isOfFloats = format == VulkanFormat.Rgba16Float || format == VulkanFormat.Rgba32Float
    val isOf10Bits = format == VulkanFormat.Rgb10A2 || format == VulkanFormat.Bgr10A2
    if (signal.isHdr && !isOfFloats && !(signal == VulkanSignal.Hdr10 && isOf10Bits)) {
      throw new IllegalArgumentException(s"${shown.label} is $format and cannot hold $signal: make it ${signal.format}")
    }
  }
}
