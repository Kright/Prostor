package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** writes down what became of lists */
final class VulkanTestWatcher extends VulkanListWatcher {
  val words = ArrayBuffer[String]()

  override def submitted(list: VulkanCommandList): Unit = words += s"${list.label} submitted with ${list.ticket.value}"

  override def givenUp(list: VulkanCommandList): Unit = words += s"${list.label} given up"
}
