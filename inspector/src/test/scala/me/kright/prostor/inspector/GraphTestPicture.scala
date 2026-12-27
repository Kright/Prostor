package me.kright.prostor.inspector

import me.kright.prostor.vulkan.VulkanTestPixels

/** a part of an image, by shares of it */
final class GraphTestPicture(pixels: VulkanTestPixels, left: Int, top: Int, width: Int, height: Int) {
  def at(x: Double, y: Double): Seq[Int] = pixels.rgba(left + (x * width).toInt, top + (y * height).toInt).take(3).toSeq
}
