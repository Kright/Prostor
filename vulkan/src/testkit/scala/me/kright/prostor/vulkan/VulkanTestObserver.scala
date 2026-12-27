package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** writes down the labels of the rows it hears of, and does `act` after each */
final class VulkanTestObserver(act: (VulkanCommandList, String) => Unit = (_, _) => ()) extends VulkanListObserver {
  val labels = ArrayBuffer[String]()

  override def rowRecorded(list: VulkanCommandList, row: Int): Unit = {
    labels += list.record.labelOf(row)
    act(list, list.record.labelOf(row))
  }
}


object VulkanTestObserver {
  /** the queue has it while `body` runs */
  def during[T](observer: VulkanListObserver)(body: => T)(using device: VulkanDevice): T = {
    device.queue.observer = observer
    try body finally device.queue.observer = null
  }

  /** `pass: Draws test/color` for each use */
  def usesOf(record: VulkanRecord): Seq[String] = (0 until record.uses.length).map { i =>
    val view = record.uses.viewOf(i)
    s"${record.labelOf(record.uses.rowOf(i))}: ${record.uses.useOf(i)} ${if (view == null) record.uses.resourceOf(i).label else view}"
  }
}
