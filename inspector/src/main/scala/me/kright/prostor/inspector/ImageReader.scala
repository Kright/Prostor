package me.kright.prostor.inspector

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuHandle

import scala.collection.immutable.ArraySeq

/** The numbers of any image of the device, for who has no panel. The owner of the queue, between frames. */
final class ImageReader(compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  private val painter = new ImagePainter(compiler)

  /** Texels of a rectangle of one mip of one layer, as the lists submitted so far have left them; a list of its own, nobody waits for it.
   *
   * @param step every so many texels, across and down
   * @throws IllegalStateException that says why there is nothing to read */
  def read(image: VulkanImage, mip: Int, layer: Int, x: Int, y: Int, width: Int, height: Int, step: Int = 1): ImageReading = {
    require(mip >= 0 && mip < image.info.mipLevels && layer >= 0 && layer < image.arrayLayers, s"${image.label}: the mip $mip of the layer $layer of ${image.shape}")
    val (wide, high) = (image.info.widthAt(mip), image.info.heightAt(mip))
    require(width > 0 && height > 0 && step > 0 && x >= 0 && y >= 0 && x + width <= wide && y + height <= high,
      s"${image.label}: $width x $height texels from $x, $y, every $step of them, and the mip has $wide x $high")

    val reading = new ImageReading(Math.ceilDiv(width, step), Math.ceilDiv(height, step), image.info.format.channels)
    reading.closeOnFailure {
      var fault: String | Null = null
      device.queue.run("inspector/read") { list =>
        fault = painter.paint(list, reading.pass, 0, 0, reading.width, reading.height, image,
          ImagePush(GpuHandle(0), mip, layer, x, y, reading.width, reading.height, ImagePainter.raw, 0f, 1f, 1f, reading.channels, taps = step))
        if (fault == null) list.read(reading.pass.views(0), reading.readback)
      }
      painter.closeUnused(since = Long.MaxValue)
      if (fault != null) throw new IllegalStateException(s"${image.label}: $fault")
      reading
    }
  }

  override def close(): Unit = painter.close()
}
