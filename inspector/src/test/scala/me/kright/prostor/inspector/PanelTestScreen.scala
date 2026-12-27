package me.kright.prostor.inspector

import imgui.ImGui
import imgui.callback.ImStrConsumer
import me.kright.prostor.imgui.ImGuiTestScreen
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice, VulkanTestPixels}

/** one panel that fills a picture, and the text in it */
final class PanelTestScreen(width: Int, height: Int, scale: Double = 1.0)(using val device: VulkanDevice)(drawPanel: => Unit) extends AutoCloseable {
  val screen = new ImGuiTestScreen(width, height, scale)
  private var logged = ""
  screen.panels.io.setSetClipboardTextFn(new ImStrConsumer { override def accept(text: String): Unit = logged = text })

  /** the text that is seen */
  def frame(isLogged: Boolean = true): String = {
    screen.frame {
      ImGui.setNextWindowPos(0f, 0f)
      ImGui.setNextWindowSize(width.toFloat, height.toFloat)
      ImGui.begin("panel")
      if (isLogged) ImGui.logToClipboard()
      drawPanel
      if (isLogged) ImGui.logFinish()
      ImGui.end()
    }
    logged
  }

  /** frames until the text is seen: a tree is counted in several, and a cold JVM is slow */
  def frameWith(text: String): String = {
    var seen = frame()
    val until = System.nanoTime() + 5_000_000_000L
    while (!seen.contains(text) && System.nanoTime() < until) seen = frame()
    assert(seen.contains(text), s"no $text in $seen")
    seen
  }

  /** @param before what the panel records before it is drawn */
  def draw(before: VulkanCommandList => Unit = _ => ()): VulkanTestPixels = {
    // a tree that is logged is drawn open
    frame(isLogged = false)
    device.queue.run("test/panel") { list =>
      before(list)
      screen.record(list)
    }
    VulkanTestPixels.of(screen.picture.whole)
  }

  override def close(): Unit = screen.close()
}
