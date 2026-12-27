package me.kright.prostor.bench

import me.kright.prostor.vulkan.VulkanFormat

import java.nio.{ByteBuffer, ByteOrder}

/** The bytes of a picture as they were on the card, rows from the top. */
final class BenchImage(val width: Int, val height: Int, val format: VulkanFormat, val bytes: Array[Byte]) {
  require(bytes.length == format.byteSize(width, height), s"${bytes.length} bytes for $width x $height of $format")
  private val texels = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

  def shape: String = s"$width x $height of $format"

  /** @param channel red, green, blue; of the formats a scene is drawn into and shown by */
  def apply(pixel: Int, channel: Int): Float = format match {
    case VulkanFormat.Rgba8 => (texels.get(4 * pixel + channel) & 0xff) / 255f
    case VulkanFormat.Rgb10A2 => (texels.getInt(4 * pixel) >>> 10 * channel & 0x3ff) / 1023f
    case VulkanFormat.Rgba16Float => java.lang.Float.float16ToFloat(texels.getShort(8 * pixel + 2 * channel))
    case VulkanFormat.B10G11R11Float =>
      val bits = texels.getInt(4 * pixel)
      // floats without a sign, of 6 bits of mantissa and of 5 for blue: those of 16 bits have 10
      val half = if (channel == 2) (bits >>> 22) << 5 else (bits >>> 11 * channel & 0x7ff) << 4
      java.lang.Float.float16ToFloat(half.toShort)
    case _ => throw new IllegalArgumentException(s"no scene is kept in $format")
  }

  /** all bits of a pixel */
  def isSame(other: BenchImage, pixel: Int): Boolean = {
    if (format.blockBytes == 8) texels.getLong(8 * pixel) == other.texels.getLong(8 * pixel) else texels.getInt(4 * pixel) == other.texels.getInt(4 * pixel)
  }
}
