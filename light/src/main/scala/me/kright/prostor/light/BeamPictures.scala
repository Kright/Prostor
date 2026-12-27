package me.kright.prostor.light

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.PackedBits
import me.kright.prostor.vulkan.*

import java.lang.Float.floatToFloat16
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.util.IdentityHashMap

/** The pictures of beams on the device, one for each [[BeamPicture]] whoever asks with it. One thread at a time. */
final class BeamPictures(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val numbers = new IdentityHashMap[BeamPicture, Integer]
  private val smooth = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, VulkanWrap.ClampToBorder, VulkanWrap.ClampToBorder))

  /** `picture` of a [[LampRow]]; the first time for a beam its picture goes to the device with the next submit */
  def apply(beam: Beam): Int = {
    val picture = beam.picture
    if (picture == null) return BeamPictures.none

    val known = numbers.get(picture)
    if (known != null) return known.intValue

    val number = BeamPictures.texture(load(picture).whole.texture.index) | BeamPictures.sampler(smooth.index)
    numbers.put(picture, number)
    number
  }

  override def close(): Unit = {
    numbers.clear()
    scope.close()
  }

  private def load(beam: BeamPicture): VulkanImage = {
    // an octahedron has no mips: its edges would not meet in them
    val mips = if (beam.isOctahedron) 1 else VulkanImageInfo.fullMipLevels(beam.columns, beam.rows)
    val image = scope(new VulkanImage(VulkanImageInfo(s"beam of ${beam.candela} cd", if (beam.colors == null) VulkanFormat.R16Float else VulkanFormat.Rgba16Float,
      beam.columns, beam.rows, mipLevels = mips, grey = beam.colors == null)))
    val colors = beam.colors
    val channels = if (colors == null) 1 else 3
    var texels = if (colors == null) beam.shares else colors
    for (mip <- 0 until mips) {
      if (mip > 0) texels = BeamPictures.halved(texels, image.info.widthAt(mip - 1), image.info.heightAt(mip - 1), channels)
      device.uploads.writeImage(image, mip)(BeamPictures.write(texels, channels, _))
    }
    image
  }
}


object BeamPictures {
  /** of a lamp whose beam is no picture */
  inline val none = -1

  private[light] val texture: PackedBits = PackedBits("the texture of a beam", shift = 0, count = 23)
  private[light] val sampler: PackedBits = PackedBits("the sampler of a beam", shift = 23, count = 8)

  /** colours have a fourth number that nobody reads */
  private def write(texels: Array[Float], channels: Int, to: MemorySegment): Unit = {
    for (i <- texels.indices) to.setAtIndex(JAVA_SHORT, if (channels == 1) i else i / 3 * 4 + i % 3, floatToFloat16(texels(i)))
  }

  /** the mean of each two by two, of each two where one row or column is left */
  private def halved(texels: Array[Float], columns: Int, rows: Int, channels: Int): Array[Float] = {
    val (halfColumns, halfRows) = (Math.max(1, columns / 2), Math.max(1, rows / 2))
    def texel(column: Int, row: Int, channel: Int): Float = texels((row * columns + column) * channels + channel)

    Array.tabulate(halfColumns * halfRows * channels) { k =>
      val (i, channel) = (k / channels, k % channels)
      val (column, row) = (i % halfColumns * 2, i / halfColumns * 2)
      val (right, below) = (Math.min(column + 1, columns - 1), Math.min(row + 1, rows - 1))
      (texel(column, row, channel) + texel(right, row, channel) + texel(column, below, channel) + texel(right, below, channel)) / 4
    }
  }
}
