package me.kright.prostor.scene.gpu

import me.kright.prostor.vulkan.VulkanCommandList

/** One of the buffers a [[GrowingBuffer]] has gone through. Its fields belong to the [[GrowingBuffer]].
 *
 * @param number grows with each
 * @param from   what lies below comes from the generations before */
private[scene] final class BufferGeneration[B](val number: Int, val buffer: B, val from: Int, val count: Int) {
  /** the list that copies it into a later one and is not submitted yet */
  var copiedBy: VulkanCommandList | Null = null
  /** that list was submitted */
  var isCopied: Boolean = false
}
