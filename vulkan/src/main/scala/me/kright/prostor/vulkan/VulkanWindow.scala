package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VkInstance

/** A window of the platform, for a [[VulkanWindowSurface]]; it outlives the surface. Called by the owner of the queue. The size is what
 * the events have told, in pixels: a question to the system may take milliseconds. */
trait VulkanWindow {
  /** a `VkSurfaceKHR`, destroyed by the caller; again after the surface was lost */
  def createSurface(instance: VkInstance): Long

  /** 0 while the window has no area */
  def width: Int

  def height: Int

  private var currentSurface: VulkanWindowSurface | Null = null

  /** what shows in it, one at a time; null for nothing. A window destroyed before it takes the whole device along on some drivers. */
  final def surface: VulkanWindowSurface | Null = currentSurface

  private[vulkan] final def surface_=(shown: VulkanWindowSurface | Null): Unit = currentSurface = shown
}
