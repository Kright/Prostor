package me.kright.prostor.engine

import me.kright.prostor.vulkan.VulkanReadback

import java.lang.foreign.MemorySegment

/** What a window of a [[ProstorApp]] shows, on its way from the GPU into memory: for each pixel red, green, blue and a byte that means nothing, rows from the top without gaps, encoded for a
 * display of sRGB. Whoever asks closes it, and the bytes are gone with it: `await().toArray(ValueLayout.JAVA_BYTE)` stays.
 *
 * @param width of the window when it was drawn, in its pixels, as `height` is */
final class ShownPixels private[engine](val width: Int, val height: Int, pixels: VulkanReadback) extends AutoCloseable {
  /** never waits; null until the GPU has answered, a frame or two later */
  def ready: MemorySegment | Null = pixels.ready

  def await(): MemorySegment = pixels.await()

  override def close(): Unit = pixels.close()
}
