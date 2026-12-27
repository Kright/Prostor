package me.kright.prostor.tone

import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The passes that fill an image from its second mip on. */
private[tone] final class MipPasses(val image: VulkanImage) {
  private val format = if (image.info.viewFormats.contains(VulkanFormat.Rgba8Srgb)) VulkanFormat.Rgba8Srgb else image.info.format

  /** of one mip each */
  val views: ArraySeq[VulkanImageView] = ArraySeq.tabulate(image.info.mipLevels)(mip => image.view(mips = mip to mip, format = format))

  /** the `i`-th reads the mip `i` */
  val passes: ArraySeq[VulkanRenderPass] = views.drop(1).map { view =>
    new VulkanRenderPass(s"${image.label}/mip", ArraySeq(VulkanAttachment(view, VulkanLoad.Discard)))
  }
}
