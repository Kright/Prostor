package me.kright.prostor.nature.ground

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanFormat, VulkanImage, VulkanImageInfo}

/** A layer for each [[WindowLevel]]. A place of the land has one texel in it wherever the window goes: its column and its row by `WindowLevel.side`. */
private[nature] final class WindowImages(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  /** metres */
  val heights: VulkanImage = image("heights", VulkanFormat.R32Float)
  /** x and z of the normal, metres to the edge of a road, metres from its middle with a sign */
  val looks: VulkanImage = image("looks", VulkanFormat.Rgba16Float)
  /** cover, the share of the sky that hills leave, 64 a texel to the border of a plot with 128 at it, the [[RoadPaint]] */
  val marks: VulkanImage = image("marks", VulkanFormat.Rgba8)

  private def image(name: String, format: VulkanFormat): VulkanImage =
    scope.addOrCloseScope(new VulkanImage(VulkanImageInfo(s"ground/$name", format, WindowLevel.side, WindowLevel.side, layers = WindowLevel.count)))

  override def close(): Unit = scope.close()
}
