package me.kright.prostor.tone

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The images of a [[Glare]] for pictures of one size: the map of an [[EyeField]], each level half as fine as the one before. */
private[tone] final class GlareLevels(val pictureWidth: Int, val pictureHeight: Int, val layers: Int)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope

  /** a texel stands exactly on four of the level before it, so sizes are rounded up; the last one is a few texels */
  val images: ArraySeq[VulkanImage] = scope.closeOnFailure {
    val count = Iterator.iterate(2)(_ * 2).indexWhere(finer => Math.max(pictureWidth, pictureHeight) <= 4 * finer) + 1
    ArraySeq.tabulate(count) { i =>
      scope(new VulkanImage(VulkanImageInfo(s"glare/$i", VulkanFormat.Rgba16Float, Math.ceilDiv(pictureWidth, 2 << i), Math.ceilDiv(pictureHeight, 2 << i),
        layers = if (layers == 1) 0 else layers, target = true)))
    }
  }

  /** all of a level anew */
  val filled: ArraySeq[VulkanRenderPass] = images.map(image => pass(image, "filled", VulkanLoad.Discard))
  /** more light into a level */
  val added: ArraySeq[VulkanRenderPass] = images.map(image => pass(image, "added", VulkanLoad.Keep))

  override def close(): Unit = scope.close()

  private def pass(image: VulkanImage, name: String, load: VulkanLoad): VulkanRenderPass =
    new VulkanRenderPass(s"${image.label}/$name", ArraySeq(VulkanAttachment(image.whole, load)))
}
