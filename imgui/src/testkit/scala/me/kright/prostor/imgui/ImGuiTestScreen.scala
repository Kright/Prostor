package me.kright.prostor.imgui

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** a picture with panels over it, in place of a window */
final class ImGuiTestScreen(val width: Int, val height: Int, scale: Double = 1.0, format: VulkanFormat = VulkanFormat.Rgba8)
                           (using val device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val glsl: ShadercCompiler = scope(new ShadercCompiler)
  val picture: VulkanImage = scope(new VulkanImage(VulkanImageInfo("test/screen", format, width, height, target = true)))
  /** what the panels are drawn over: red, green and blue of 0.2, 0.4, 0.6 */
  val cleared: VulkanRenderPass = new VulkanRenderPass("cleared", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Clear(0.2f, 0.4f, 0.6f, 1f))))
  val over: VulkanRenderPass = new VulkanRenderPass("panels", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Keep)))
  val panels: ImGuiPanels = scope(new ImGuiPanels("test", glsl, over.targets, scale))

  inline def frame(inline body: Unit): Unit = panels.frame(width, height, dt = 1.0 / 60)(body)

  /** the same panels for several frames: a window finds its size in the first */
  def settle(frames: Int = 3)(body: => Unit): this.type = {
    for (_ <- 0 until frames) frame(body)
    this
  }

  def draw(): VulkanTestPixels = {
    device.queue.run("test/panels")(record(_))
    VulkanTestPixels.of(picture.whole)
  }

  def record(list: VulkanCommandList, signal: VulkanSignal = VulkanSignal.Srgb8, paper: Double = 1): Unit = {
    list.render(cleared)(_ => ())
    list.render(over)(render => panels.draw(list, render, signal, paper))
  }

  override def close(): Unit = scope.close()
}


object ImGuiTestScreen {
  val background: Seq[Int] = Seq(51, 102, 153, 255)
}
