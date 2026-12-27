package me.kright.prostor.vulkan

import scala.collection.immutable.ArraySeq

/** Every image can be sampled and copied, from and into.
 *
 * @param layers      0 for a single picture; an array of one layer is still an array to a shader
 * @param target      drawn into, as colour or as depth by the format
 * @param storage     written by compute
 * @param grey        a shader that samples it finds its first number in r, g and b, and 1 in a; not for one that is drawn into or written by compute
 * @param viewFormats besides `format`, with texels of as many bytes: [[VulkanImage.view]] takes one of them */
final case class VulkanImageInfo(label: String,
                                 format: VulkanFormat,
                                 width: Int,
                                 height: Int,
                                 mipLevels: Int = 1,
                                 layers: Int = 0,
                                 samples: Int = 1,
                                 target: Boolean = false,
                                 storage: Boolean = false,
                                 grey: Boolean = false,
                                 viewFormats: ArraySeq[VulkanFormat] = ArraySeq.empty) {
  require(width > 0 && height > 0 && layers >= 0, s"$label: an image of $width x $height, $layers layers")
  require(mipLevels >= 1 && mipLevels <= VulkanImageInfo.fullMipLevels(width, height), s"$label: $mipLevels mips of $width x $height")
  require(samples == 1 || (mipLevels == 1 && !storage), s"$label: an image of $samples samples has one mip and is no storage image")
  require(!grey || !target && !storage, s"$label: a grey image is sampled alone")
  for (other <- viewFormats) require(other.hasTexelsOf(format), s"$label: a view of $other into an image of $format, their texels differ")

  def widthAt(mip: Int): Int = Math.max(1, width >> mip)

  def heightAt(mip: Int): Int = Math.max(1, height >> mip)
}


object VulkanImageInfo {
  /** down to one texel */
  def fullMipLevels(width: Int, height: Int): Int = 32 - Integer.numberOfLeadingZeros(Math.max(width, height))
}
