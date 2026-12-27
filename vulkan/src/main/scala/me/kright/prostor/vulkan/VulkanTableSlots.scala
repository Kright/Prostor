package me.kright.prostor.vulkan

/** Which places of one array of the table are taken, and by whom. The one free for the longest is taken first, so what a stale index
 * reads is not soon hidden by another. Any thread.
 *
 * @param sizeIs where the size comes from, for the message */
private[vulkan] final class VulkanTableSlots(val name: String, val size: Int, sizeIs: String) {
  private val taken = new Array[Boolean](size)
  private val owners = new Array[VulkanResource | Null](size)
  private val views = new Array[VulkanImageView | Null](size)
  /** a ring of `freeCount` indices from `firstFree` */
  private val free = Array.range(0, size)
  private var firstFree = 0
  private var freeCount = size

  /** @param owner null for what lives as long as the device
   * @param view  null for what is no view of a [[VulkanImage]] */
  def take(owner: VulkanResource | Null, view: VulkanImageView | Null): Int = synchronized {
    if (freeCount == 0) {
      val who = if (owner == null) "a sampler" else owner.label
      throw new VulkanException(s"$who: the table is full, `$name` has $size slots, $sizeIs")
    }
    val index = free(firstFree)
    firstFree = (firstFree + 1) % size
    freeCount -= 1
    taken(index) = true
    owners(index) = owner
    views(index) = view
    index
  }

  def give(index: Int): Unit = synchronized {
    taken(index) = false
    owners(index) = null
    views(index) = null
    free(((firstFree.toLong + freeCount) % size).toInt) = index
    freeCount += 1
  }

  /** of an index without a [[fault]]; null for what is no view of a [[VulkanImage]] */
  def viewAt(index: Int): VulkanImageView | Null = synchronized(views(index))

  /** why a shader must not use the slot; null if it may */
  def fault(index: Int): String | Null = synchronized {
    if (index < 0 || index >= size) return s"$index, and `$name` has $size slots"
    if (!taken(index)) return s"$index, and this slot of `$name` is empty: what was there is closed"
    val owner = owners(index)
    if (owner != null && owner.isClosed) s"$index, and in this slot of `$name` is ${owner.label}, which is closed" else null
  }
}
