package me.kright.prostor.vulkan

import java.lang.foreign.{MemorySegment, ValueLayout}
import java.nio.file.Path

/** one mip of one layer on the CPU, of a format of four bytes a texel */
final class VulkanTestPixels(val width: Int, val height: Int, val bytes: Array[Byte]) {
  assert(bytes.length == width * height * 4)

  /** red, green, blue, alpha, 0 to 255; row 0 is the top */
  def rgba(x: Int, y: Int): Seq[Int] = Seq.tabulate(4)(channel => bytes((y * width + x) * 4 + channel) & 0xff)

  def float(x: Int, y: Int): Float = MemorySegment.ofArray(bytes).get(ValueLayout.JAVA_FLOAT_UNALIGNED, (y * width + x) * 4L)

  val all: PixelPlaces = new PixelPlaces(width, height)

  def isSame(other: VulkanTestPixels, x: Int, y: Int): Boolean = rgba(x, y) == other.rgba(x, y)

  /** a PNG to look at */
  def save(name: String)(using device: VulkanDevice): this.type = {
    VulkanPng.save(width, height, MemorySegment.ofArray(bytes), VulkanTestPixels.file(name))
    this
  }
}


object VulkanTestPixels {
  /** in `target/pictures` of the module; a system without a language, as over ssh, has no letters but those of ASCII for a path */
  def file(name: String)(using device: VulkanDevice): Path =
    Path.of("target", "pictures", device.toString.replaceAll("[^A-Za-z0-9]+", "-"), s"${name.replaceAll("[^ -~]+", "")}.png")

  def of(view: VulkanImageView)(using VulkanDevice): VulkanTestPixels = {
    new VulkanTestPixels(view.width, view.height, VulkanTestPictures.read(view))
  }
}
