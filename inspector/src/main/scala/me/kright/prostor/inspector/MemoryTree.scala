package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanImage, VulkanLifetimes, VulkanResource}

import scala.collection.immutable.ArraySeq

/** The resources of a device with memory of their own, by the paths of their labels. They are counted anew when some are made or closed, a
 * few in every frame: tens of thousands at once would hold a frame up. */
private[inspector] final class MemoryTree(lifetimes: VulkanLifetimes) {
  private val resources = new LiveResources(lifetimes)
  private var shown = new MemoryNode("", parent = null, depth = -1)
  private var sums = new MemorySums
  private var part = ""

  private var counting = ArraySeq.empty[VulkanResource]
  private var counted = 0
  private var growing = shown
  private var growingSums = sums

  /** no name itself, all are inside */
  def root: MemoryNode = shown

  /** of all there are, whatever their labels */
  def total: MemorySums = sums

  /** Goes on for `budgetNs`.
   *
   * @param labelPart of the labels in the tree; empty for all
   * @return whether [[root]] is another now */
  def grow(labelPart: String, budgetNs: Long): Boolean = {
    if (labelPart != part) {
      part = labelPart
      resources.forget()
      counting = ArraySeq.empty
    }
    if (counting.isEmpty) {
      val live = resources.poll()
      if (live == null) return false
      counting = live
      counted = 0
      growing = new MemoryNode("", parent = null, depth = -1)
      growingSums = new MemorySums
    }

    val until = System.nanoTime() + budgetNs
    while ({
      val end = Math.min(counted + MemoryTree.atOnce, counting.length)
      while (counted < end) {
        count(counting(counted))
        counted += 1
      }
      counted < counting.length && System.nanoTime() < until
    }) ()
    val isDone = counted == counting.length
    if (isDone) {
      counting = ArraySeq.empty
      shown = growing
      sums = growingSums
    }
    isDone
  }

  private def count(resource: VulkanResource): Unit = {
    val bytes = resource.allocatedBytes
    if (bytes > 0) {
      growingSums.add(bytes, isImage = resource.isInstanceOf[VulkanImage])
      if (resource.label.contains(part)) growing.add(resource.label, start = 0, bytes, resource.shape)
    }
  }
}


private object MemoryTree {
  /** between two looks at the clock */
  private inline val atOnce = 16
}
