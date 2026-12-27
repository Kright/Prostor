package me.kright.prostor.inspector

import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** What pictures of images are painted into, made anew for another size in steps of [[ImageTarget.step]]. */
private[inspector] final class ImageTarget(label: String, format: VulkanFormat = VulkanFormat.Rgba8)(using VulkanDevice) extends AutoCloseable {
  private var made: VulkanRenderPass | Null = null

  /** clears the rectangle it is begun for; null before the first [[fit]] and after [[close]] */
  def pass: VulkanRenderPass | Null = made

  def image: VulkanImage | Null = {
    val pass = made
    if (pass == null) null else pass.views(0).image
  }

  /** @return an image of this size at least */
  def fit(width: Int, height: Int): VulkanImageView = {
    val last = made
    val (wide, high) = (roundedUp(width), roundedUp(height))
    if (last != null && last.width == wide && last.height == high) return last.views(0)

    close()
    val image = new VulkanImage(VulkanImageInfo(label, format, wide, high, target = true))
    made = new VulkanRenderPass(label, ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
    image.whole
  }

  /** the next [[fit]] makes it again */
  override def close(): Unit = {
    val last = image
    if (last != null) last.close()
    made = null
  }

  /** the edge of a panel is dragged by a pixel a frame */
  private def roundedUp(size: Int): Int = if (size == 1) 1 else Math.ceilDiv(size, ImageTarget.step) * ImageTarget.step
}


private object ImageTarget {
  private inline val step = 64
}
