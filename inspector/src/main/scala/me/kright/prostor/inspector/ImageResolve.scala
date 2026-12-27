package me.kright.prostor.inspector

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** An image of several samples and one of its size where they become one: the mean of a colour, the farthest of a depth, or its first where
 * the device has no other. */
private[inspector] final class ImageResolve(val from: VulkanImage)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val to: VulkanImage = scope.addOrCloseScope(new VulkanImage(from.info.copy(label = "inspector/resolved", samples = 1)))

  val pass: VulkanRenderPass = scope.closeOnFailure {
    val into = to.whole
    if (from.info.format.depth) {
      val resolve = if (device.has(VulkanFeature.DepthResolveMinMax)) VulkanResolve.Min(into) else VulkanResolve.Sample0(into)
      new VulkanRenderPass(to.label, ArraySeq.empty, VulkanAttachment(from.whole, VulkanLoad.Keep, resolve = resolve))
    } else {
      new VulkanRenderPass(to.label, ArraySeq(VulkanAttachment(from.whole, VulkanLoad.Keep, resolve = VulkanResolve.Average(into))))
    }
  }

  /** by `System.nanoTime` */
  var usedNs = 0L

  override def close(): Unit = scope.close()
}
