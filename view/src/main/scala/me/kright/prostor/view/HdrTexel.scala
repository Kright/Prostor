package me.kright.prostor.view

import me.kright.prostor.vulkan.VulkanFormat

import java.lang.Float.float16ToFloat
import java.lang.foreign.{MemorySegment, ValueLayout}

/** The numbers of a texel of an [[HdrPicture]] that was read back. */
object HdrTexel {
  /** as it is stored
   *
   * @param format  one of [[HdrPicture.colorFormats]]
   * @param channel 0 for red, 1 for green, 2 for blue */
  def channel(texels: MemorySegment, index: Long, format: VulkanFormat, channel: Int): Double = float16ToFloat {
    if (format == VulkanFormat.Rgba16Float) texels.getAtIndex(ValueLayout.JAVA_SHORT_UNALIGNED, 4 * index + channel)
    else {
      // 11, 11 and 10 bits from the lowest up: halves without the sign and the end of the mantissa
      val packed = texels.getAtIndex(ValueLayout.JAVA_INT_UNALIGNED, index)
      (channel match {
        case 0 => (packed & 0x7ff) << 4
        case 1 => (packed >>> 11 & 0x7ff) << 4
        case 2 => (packed >>> 22) << 5
      }).toShort
    }
  }

  def radiance(texels: MemorySegment, index: Long, format: VulkanFormat, scale: Double): Radiance = {
    def nits(ofChannel: Int): Double = channel(texels, index, format, ofChannel) / scale

    Radiance(nits(0), nits(1), nits(2))
  }
}
