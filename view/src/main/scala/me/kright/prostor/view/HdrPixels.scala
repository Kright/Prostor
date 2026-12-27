package me.kright.prostor.view

import me.kright.prostor.vulkan.{VulkanFormat, VulkanReadback}

import java.lang.foreign.MemorySegment

/** The light of a rectangle of an [[HdrPicture]], on its way from the GPU into memory: for each pixel red, green, blue in the linear primaries of Rec. 709 and a number that means nothing, half floats,
 * rows from the top without gaps. Whoever asks closes it, and the numbers are gone with it: `await().toArray(ValueLayout.JAVA_SHORT)` stays.
 *
 * @param exposure  per cd/m², by which the picture was drawn
 * @param nitsOfOne cd/m² of a pixel that holds 1; halves of cd/m² would end below the sun and lose a night */
final class HdrPixels private[view](val width: Int, val height: Int, val exposure: Double, val nitsOfOne: Double, pixels: VulkanReadback) extends AutoCloseable {
  /** never waits; null until the list is done */
  def ready: MemorySegment | Null = pixels.ready

  def await(): MemorySegment = pixels.await()

  /** waits as [[await]] does
   *
   * @param y from the top */
  def radiance(x: Int, y: Int): Radiance = {
    require(x >= 0 && x < width && y >= 0 && y < height, s"the pixel $x, $y of $width x $height")
    HdrTexel.radiance(await(), y.toLong * width + x, VulkanFormat.Rgba16Float, scale = 1 / nitsOfOne)
  }

  override def close(): Unit = pixels.close()
}
