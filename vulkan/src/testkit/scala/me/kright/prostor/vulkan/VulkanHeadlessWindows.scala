package me.kright.prostor.vulkan

import org.lwjgl.vulkan.EXTHeadlessSurface.VK_EXT_HEADLESS_SURFACE_EXTENSION_NAME
import org.lwjgl.vulkan.KHRSurface.VK_KHR_SURFACE_EXTENSION_NAME

import scala.collection.immutable.ArraySeq

/** windows without a display; `prostor-glfw` runs the same tests on a desktop */
trait VulkanHeadlessWindows extends VulkanTestWindows {
  override protected def instanceExtensions: ArraySeq[String] = ArraySeq(VK_KHR_SURFACE_EXTENSION_NAME, VK_EXT_HEADLESS_SURFACE_EXTENSION_NAME)

  override protected def whyCancelled(card: VulkanPhysicalDevice): String | Null = {
    if (card.driver.startsWith("NVIDIA")) "the driver of NVIDIA kills the process when it is asked about a surface without a window" else null
  }

  override protected def open(width: Int, height: Int): VulkanTestWindow = new VulkanHeadlessWindow(width, height)
}
