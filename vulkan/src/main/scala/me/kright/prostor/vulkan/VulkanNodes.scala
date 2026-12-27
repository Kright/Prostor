package me.kright.prostor.vulkan

/** The times and the copied bytes of rows gathered by the path of their labels, over all records added since [[reset]]: those of a frame, or
 * of many. A node is kept once made, so a frame like the one before allocates nothing, and a label with the number of a frame in it grows the
 * tree for ever. One thread. */
final class VulkanNodes {
  /** no row itself, its children are the rows inside no other */
  val root: VulkanNode = new VulkanNode("", null)

  private var nodeOfRow = new Array[VulkanNode](16)

  /** @param record of a list that is done */
  def add(record: VulkanRecord): Unit = {
    if (nodeOfRow.length < record.rowCount) nodeOfRow = new Array[VulkanNode](record.rowCount * 2)
    var row = 0
    while (row < record.rowCount) {
      val parent = record.parentOf(row)
      val node = (if (parent < 0) root else nodeOfRow(parent)).child(record.labelOf(row))
      node.add(record.cpuNsOf(row), record.gpuNsOf(row), record.bytesOf(row))
      nodeOfRow(row) = node
      row += 1
    }
  }

  /** the sums are 0 again, the nodes stay */
  def reset(): Unit = root.reset()
}
