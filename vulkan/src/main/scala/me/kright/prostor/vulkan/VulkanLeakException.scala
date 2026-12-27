package me.kright.prostor.vulkan

import scala.collection.immutable.ArraySeq

/** what was open when its device was closed; suppressed are the places where the resources were made */
final class VulkanLeakException(deviceName: String, val resources: ArraySeq[VulkanResource], val lists: ArraySeq[String])
  extends RuntimeException(VulkanLeakException.text(deviceName, resources, lists)) {
  resources.foreach(resource => addSuppressed(resource.created))
}


object VulkanLeakException {
  private def text(deviceName: String, resources: ArraySeq[VulkanResource], lists: ArraySeq[String]): String = {
    val lines = resources.map(resource => s"${resource.label}: ${resource.shape}, ${sizeText(resource.allocatedBytes)}") ++
      lists.map(label => s"$label: a command list neither submitted nor closed")
    s"$deviceName: ${lines.length} left open, ${sizeText(resources.map(_.allocatedBytes).sum)}\n  ${lines.mkString("\n  ")}"
  }
}
