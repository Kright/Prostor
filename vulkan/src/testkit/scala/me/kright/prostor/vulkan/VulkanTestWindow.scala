package me.kright.prostor.vulkan

import org.lwjgl.vulkan.KHRSurface.VK_ERROR_SURFACE_LOST_KHR
import org.lwjgl.vulkan.VkInstance

/** a window that is resized by the test, may tell that it has no area and may refuse a surface */
abstract class VulkanTestWindow extends VulkanWindow with AutoCloseable {
  var surfacesMade = 0
  var isMinimized = false
  var isLost = false

  /** the window has this size when it returns */
  def resize(width: Int, height: Int): Unit

  protected def makeSurface(instance: VkInstance): Long

  protected def currentWidth: Int

  protected def currentHeight: Int

  final override def createSurface(instance: VkInstance): Long = {
    if (isLost) throw new VulkanException("lost on purpose", result = VK_ERROR_SURFACE_LOST_KHR)
    surfacesMade += 1
    makeSurface(instance)
  }

  final override def width: Int = if (isMinimized) 0 else currentWidth

  final override def height: Int = if (isMinimized) 0 else currentHeight
}
