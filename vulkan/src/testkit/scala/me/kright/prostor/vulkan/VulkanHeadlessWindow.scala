package me.kright.prostor.vulkan

import org.lwjgl.vulkan.EXTHeadlessSurface.vkCreateHeadlessSurfaceEXT
import org.lwjgl.vulkan.{VkHeadlessSurfaceCreateInfoEXT, VkInstance}

/** a window without a screen, which takes any size it is told */
final class VulkanHeadlessWindow(protected var currentWidth: Int, protected var currentHeight: Int) extends VulkanTestWindow {
  override def resize(width: Int, height: Int): Unit = {
    currentWidth = width
    currentHeight = height
  }

  override protected def makeSurface(instance: VkInstance): Long = VulkanCall.handle("vkCreateHeadlessSurfaceEXT") { (stack, made) =>
    vkCreateHeadlessSurfaceEXT(instance, VkHeadlessSurfaceCreateInfoEXT.calloc(stack).sType$Default(), null, made)
  }

  override def close(): Unit = ()
}
