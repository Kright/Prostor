package me.kright.prostor.inspector

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.immutable.ArraySeq

/** Numbers of an image on their way from the GPU: [[ImageReader.read]]. */
final class ImageReading private[inspector](val width: Int, val height: Int, val channels: Int)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val target = scope(new VulkanImage(VulkanImageInfo("inspector/read", VulkanFormat.Rgba32Float, width, height, target = true)))
  private[inspector] val pass: VulkanRenderPass = new VulkanRenderPass("inspector/read", ArraySeq(VulkanAttachment(target.whole, VulkanLoad.Clear(0f, 0f, 0f, 0f))))
  private[inspector] val readback: VulkanReadback = scope.addOrCloseScope(new VulkanReadback("inspector/read", target.whole.bytes))

  /** never waits; null until the GPU has answered */
  def ready: ImageNumbers | Null = {
    val bytes = readback.ready
    if (bytes == null) null else numbersOf(bytes)
  }

  def await(): ImageNumbers = numbersOf(readback.await())

  override def close(): Unit = scope.close()

  private def numbersOf(bytes: MemorySegment): ImageNumbers = {
    val stored = new Array[Float](4 * width * height)
    MemorySegment.copy(bytes, ValueLayout.JAVA_FLOAT, 0, stored, 0, stored.length)
    new ImageNumbers(width, height, channels, stored)
  }
}
