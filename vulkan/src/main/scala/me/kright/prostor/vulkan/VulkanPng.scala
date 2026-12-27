package me.kright.prostor.vulkan

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.lang.foreign.{MemorySegment, ValueLayout}
import java.nio.ByteOrder
import java.nio.file.{Files, Path}
import javax.imageio.ImageIO
import scala.util.Using

/** A frame seen without a window: for tests, tools and agents. */
object VulkanPng {
  /** What the lists submitted so far have left in the picture. By the owner of the queue, between frames: it submits a list of its own and
   * waits for it.
   *
   * @param shown one mip of one layer of [[VulkanFormat.Rgba8]]; what it holds is encoded already
   * @param file  its folder is made if there is none */
  def save(shown: VulkanImageView, file: Path)(using device: VulkanDevice): Unit = {
    require(shown.format == VulkanFormat.Rgba8 && shown.mipCount == 1 && shown.layerCount == 1,
      s"$shown goes into $file: a png is made of one mip of one layer of Rgba8, not of ${shown.image.shape}")

    Using.resource(new VulkanReadback(s"${shown.image.label}/png", shown.bytes)) { pixels =>
      device.queue.run("png")(_.read(shown, pixels))
      save(shown.width, shown.height, pixels.await(), file)
    }
  }

  /** @param rgba four bytes a pixel, rows from the top; alpha is dropped */
  def save(width: Int, height: Int, rgba: MemorySegment, file: Path): Unit = {
    val bytes = encode(width, height, rgba)
    Files.createDirectories(file.toAbsolutePath.getParent)
    Files.write(file, bytes)
  }

  /** The bytes of such a file, on any thread. */
  def encode(width: Int, height: Int, rgba: MemorySegment): Array[Byte] = {
    require(rgba.byteSize == width * height * 4L, s"${rgba.byteSize} bytes for a png of $width x $height pixels")
    val redFirst = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN)
    val pixels = Array.tabulate(width * height)(i => rgba.get(redFirst, i * 4L) >>> 8)
    val image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    image.setRGB(0, 0, width, height, pixels, 0, width)
    val bytes = new ByteArrayOutputStream
    ImageIO.write(image, "png", bytes)
    bytes.toByteArray.nn
  }
}
