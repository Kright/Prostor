package me.kright.prostor.tone

import me.kright.prostor.vulkan.VulkanImage

import scala.collection.immutable.ArraySeq

/** What is made once for each image, at the first [[of]]; that of closed images is dropped when another is made. Any thread. */
private[tone] final class PerImage[T](make: VulkanImage => T) {
  /** of two threads that add one at once an entry may be lost and is made again */
  @volatile private var known = ArraySeq.empty[(image: VulkanImage, made: T)]

  def images: ArraySeq[VulkanImage] = known.map(_.image)

  def of(image: VulkanImage): T = {
    val before = known
    var i = 0
    while (i < before.length) {
      if (before(i).image eq image) return before(i).made
      i += 1
    }

    val made = make(image)
    known = before.filterNot(_.image.isClosed) :+ (image, made)
    made
  }
}
