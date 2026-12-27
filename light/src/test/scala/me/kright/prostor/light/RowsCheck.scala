package me.kright.prostor.light

import me.kright.prostor.light.lamp.KeptRows
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice, VulkanReadback}

/** Rows that were kept are to be what they would be if all were written now: nobody has forgotten to tell of a change. */
private[light] final class RowsCheck(rows: KeptRows[?])(using device: VulkanDevice) {
  private var kept: VulkanReadback | Null = null
  private var count = 0

  /** after the rows are sent in `list` */
  def keep(list: VulkanCommandList, count: Int): Unit = if (count > 0) {
    this.count = count
    kept = read(list)
  }

  /** when the list is done
   *
   * @param send sends the same rows in another one */
  def require(send: VulkanCommandList => Unit): Unit = {
    val before = kept
    if (before != null) {
      rows.changeAll()
      var written: VulkanReadback | Null = null
      device.queue.run("test/rows") { list =>
        send(list)
        written = read(list)
      }.await()
      val differs = before.await().mismatch(written.nn.await())
      assert(differs < 0, s"the row ${differs / rows.kept.elementBytes} is not as it should be")
      before.close()
      written.nn.close()
    }
  }

  private def read(list: VulkanCommandList): VulkanReadback = {
    val part = rows.kept.slice(0, count)
    val readback = new VulkanReadback("test/rows", part.bytes)
    list.read(part, readback)
    readback
  }
}
