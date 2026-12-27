package me.kright.prostor.scene

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{PixelPlaces, VulkanDevice, VulkanImage, VulkanReadback}

import java.lang.foreign.ValueLayout

/** four numbers for each pixel of a view */
final class ViewTestPixels(val width: Int, height: Int, stored: Array[Byte]) {
  private val texels = java.lang.foreign.MemorySegment.ofArray(stored)
  val all: PixelPlaces = new PixelPlaces(width, height)

  def apply(x: Int, y: Int, channel: Int): Double = java.lang.Float.float16ToFloat(texels.get(ValueLayout.JAVA_SHORT_UNALIGNED, 8L * (y * width + x) + 2 * channel))
}


object ViewTestPixels {
  def of(numbers: VulkanImage)(using device: VulkanDevice): ViewTestPixels = withScope { scope =>
    val readback = scope(new VulkanReadback("test/numbers", numbers.whole.bytes))
    device.queue.run("test/numbers")(_.read(numbers.whole, readback))
    new ViewTestPixels(numbers.info.width, numbers.info.height, readback.await().toArray(ValueLayout.JAVA_BYTE))
  }
}
