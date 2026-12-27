package me.kright.prostor.vulkan

/** a suite with windows */
trait VulkanTestWindows extends VulkanDeviceSuite {
  protected def open(width: Int, height: Int): VulkanTestWindow

  /** the events of all windows, once a frame */
  protected def poll(): Unit = ()
}
