package me.kright.prostor.sky

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*

/** What a [[CloudKey]] has besides for an eye that is near clouds or over them. */
private[sky] final class CloudKeyUp(detail: CloudsDetail)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  /** the picture of the lower half of directions */
  val lowerMips = new MipChain(table("lower", detail.side, mips = 9))
  val lower: VulkanImage = lowerMips.image
  val lowerTarget: VulkanImageView = lower.view(mips = 0 to 0)
  /** how far clouds are in the upper picture, and in the lower one */
  val metres: VulkanImage = table("metres", detail.side / 2, VulkanFormat.Rg16Float)
  val metresLower: VulkanImage = table("metresLower", detail.side / 2, VulkanFormat.Rg16Float)
  /** both pictures with near clouds in them, for tables */
  val small: VulkanImage = table("small", 64)
  val smallLower: VulkanImage = table("smallLower", 64)

  override def close(): Unit = scope.close()

  private def table(name: String, side: Int, format: VulkanFormat = VulkanFormat.Rgba16Float, mips: Int = 1): VulkanImage = {
    scope.addOrCloseScope(SkyPrograms.table(s"clouds/$name", TableSize(side, side), format = format, mips = mips))
  }
}
