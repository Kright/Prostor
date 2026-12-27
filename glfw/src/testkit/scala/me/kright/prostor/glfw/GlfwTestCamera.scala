package me.kright.prostor.glfw

import me.kright.prostor.vulkan.*
import org.lwjgl.glfw.GLFW.glfwSetWindowShouldClose

/** what the example of the README flies, for some frames */
final class GlfwTestCamera(frames: Int, window: Long)(using VulkanDevice) extends AutoCloseable {
  private val image = new VulkanImage(VulkanImageInfo("camera/picture", VulkanFormat.Rgba8, 128, 72))
  private val sky = new VulkanImage(VulkanImageInfo("camera/sky", VulkanFormat.Rgba8, 128, 72))
  VulkanTestPictures.upload(sky.whole, VulkanTestPictures.noise(sky.whole, seed = 1))

  var framesLeft: Int = frames

  def picture: VulkanImageView = image.whole

  def turn(dx: Double, dy: Double): Unit = ()

  def go(): Unit = ()

  def steer(axis: Float): Unit = ()

  def draw(list: VulkanCommandList): Unit = {
    framesLeft -= 1
    if (framesLeft == 0) glfwSetWindowShouldClose(window, true)
    list.copy(sky.whole, image.whole)
  }

  override def close(): Unit = {
    image.close()
    sky.close()
  }
}
