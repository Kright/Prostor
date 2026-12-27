package me.kright.prostor.view

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{PixelPlaces, VulkanDevice, VulkanFormat, VulkanReadback, VulkanTestPixels}

import java.lang.foreign.{MemorySegment, ValueLayout}

/** one layer of a resolved picture on the CPU
 *
 * @param stored as the readback has it */
final class HdrTestPixels(val width: Int, val height: Int, val stored: Array[Byte], format: VulkanFormat, scale: Double) {
  private val texels = MemorySegment.ofArray(stored)

  /** row 0 is the top */
  def nits(x: Int, y: Int): Radiance = Radiance(texel(x, y, 0) / scale, texel(x, y, 1) / scale, texel(x, y, 2) / scale)

  /** as it is stored */
  def texel(x: Int, y: Int, channel: Int): Double = HdrTexel.channel(texels, y * width + x, format, channel)

  val all: PixelPlaces = new PixelPlaces(width, height)

  /** a PNG to look at: [[HdrPicture.white]] is white, all above it too */
  def save(name: String)(using VulkanDevice): this.type = {
    val rgba = new Array[Byte](width * height * 4)
    for ((x, y) <- all; channel <- 0 until 3) {
      rgba((y * width + x) * 4 + channel) = Math.round(255 * SrgbCurve.fromLinear(Math.clamp(texel(x, y, channel) / HdrPicture.white, 0.0, 1.0))).toByte
    }
    new VulkanTestPixels(width, height, rgba).save(name)
    this
  }
}


object HdrTestPixels {
  /** as the lists submitted so far have left it */
  def of(picture: HdrPicture, layer: Int = 0)(using device: VulkanDevice): HdrTestPixels = withScope { scope =>
    val view = picture.resolved.view(layers = layer to layer)
    val readback = scope(new VulkanReadback("test/pixels", view.bytes))
    device.queue.run("test/pixels")(_.read(view, readback))
    new HdrTestPixels(picture.width, picture.height, readback.await().toArray(ValueLayout.JAVA_BYTE), picture.colorFormat, picture.scale)
  }
}
