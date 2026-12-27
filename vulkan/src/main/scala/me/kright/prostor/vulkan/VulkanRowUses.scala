package me.kright.prostor.vulkan

/** What the rows of a [[VulkanRecord]] use, in the order of the commands; empty while the queue has no [[VulkanQueue.observer]]. It keeps an
 * object that is closed, not its memory. */
final class VulkanRowUses private[vulkan] {
  private var rows = new Array[Int](0)
  private var uses = new Array[VulkanRowUse](0)
  /** a [[VulkanImageView]] or a [[VulkanResource]] that is no image */
  private var targets = new Array[AnyRef | Null](0)
  private var count = 0

  def length: Int = count

  /** the innermost row that was open, also inside of a bracket */
  def rowOf(index: Int): Int = rows(index)

  def useOf(index: Int): VulkanRowUse = uses(index)

  /** null for what is no image */
  def viewOf(index: Int): VulkanImageView | Null = targets(index) match {
    case view: VulkanImageView => view
    case _ => null
  }

  def resourceOf(index: Int): VulkanResource = targets(index) match {
    case view: VulkanImageView => view.image
    case other => other.asInstanceOf[VulkanResource]
  }

  /** once a row, however often it is pushed */
  private[vulkan] def add(row: Int, use: VulkanRowUse, target: VulkanImageView | VulkanResource): Unit = {
    var i = count - 1
    while (i >= 0 && rows(i) == row) {
      if ((targets(i) eq target) && uses(i) == use) return
      i -= 1
    }
    if (count == rows.length) grow(atLeast = count + 1)
    rows(count) = row
    uses(count) = use
    targets(count) = target
    count += 1
  }

  /** @param firstRow what the row 0 of `other` is here */
  private[vulkan] def append(other: VulkanRowUses, firstRow: Int): Unit = {
    val first = count
    if (first + other.count > rows.length) grow(atLeast = first + other.count)
    count += other.count
    System.arraycopy(other.rows, 0, rows, first, other.count)
    System.arraycopy(other.uses, 0, uses, first, other.count)
    System.arraycopy(other.targets, 0, targets, first, other.count)
    var i = first
    while (i < count) {
      rows(i) += firstRow
      i += 1
    }
  }

  private[vulkan] def clear(): Unit = {
    java.util.Arrays.fill(targets.asInstanceOf[Array[AnyRef]], 0, count, null)
    count = 0
  }

  private def grow(atLeast: Int): Unit = {
    val room = Math.max(atLeast, Math.max(rows.length * 2, 64))
    rows = java.util.Arrays.copyOf(rows, room)
    uses = java.util.Arrays.copyOf(uses, room)
    targets = java.util.Arrays.copyOf(targets.asInstanceOf[Array[AnyRef]], room).asInstanceOf[Array[AnyRef | Null]]
  }
}
