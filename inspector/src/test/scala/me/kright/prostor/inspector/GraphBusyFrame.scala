package me.kright.prostor.inspector

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Three displays with 19 passes each: shadows, the world, a chain of levels, two pictures; and a copy of one of them. */
final class GraphBusyFrame(width: Int = 32, height: Int = 32)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val shadows, levels, shown = ArraySeq.tabulate(3)(_ => new Array[VulkanImage](8))
  private val depth = target("world/depth", VulkanFormat.D32Float)
  for (display <- 0 until 3; i <- 0 until 8) {
    shadows(display)(i) = target(s"shadow/$display/$i", VulkanFormat.D32Float)
    levels(display)(i) = target(s"glare/$display/$i", VulkanFormat.Rgba8)
    shown(display)(i) = target(s"shown/$display/$i", VulkanFormat.Rgba8)
  }
  private val collected = target("collected", VulkanFormat.Rgba8)

  def record(list: VulkanCommandList, displays: Int = 3): Unit = list.scope("frame") {
    for (display <- 0 until displays) list.scope(s"display $display") {
      list.scope("shadows") {
        for (image <- shadows(display)) list.render(depthOnly("cascade", image))(_ => ())
      }
      list.render(new VulkanRenderPass("world", ArraySeq(VulkanAttachment(shown(display)(0).whole, VulkanLoad.Clear(0f, 0f, 1f, 1f))),
        VulkanAttachment(depth.whole, VulkanLoad.ClearDepth(0f))))(_ => ())
      list.blit(shown(display)(0).whole, levels(display)(0).whole)
      for (i <- 1 until 8) list.blit(levels(display)(i - 1).whole, levels(display)(i).whole)
      list.blit(levels(display)(7).whole, shown(display)(1).whole)
      list.blit(shown(display)(0).whole, shown(display)(2).whole)
    }
    for (display <- 0 until displays) list.blit(shown(display)(1).whole, collected.whole)
  }

  private def depthOnly(label: String, image: VulkanImage): VulkanRenderPass =
    new VulkanRenderPass(label, ArraySeq.empty, VulkanAttachment(image.whole, VulkanLoad.ClearDepth(0f)))

  private def target(label: String, format: VulkanFormat): VulkanImage = scope(new VulkanImage(VulkanImageInfo(label, format, width, height, target = true)))

  override def close(): Unit = scope.close()
}
