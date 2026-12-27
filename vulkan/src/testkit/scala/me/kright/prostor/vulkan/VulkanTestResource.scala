package me.kright.prostor.vulkan

abstract class VulkanTestResource(label: String)(using VulkanDevice) extends VulkanResource(label) {
  override def allocatedBytes: Long = 0L

  override def shape: String = "nothing"
}
