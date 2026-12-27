package me.kright.prostor.imgui

import imgui.ImGui
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glfw.GlfwTestInput.*
import me.kright.prostor.glfw.{Glfw, GlfwWindow}
import me.kright.prostor.vulkan.VulkanDevice
import org.lwjgl.glfw.GLFW.*

/** who sits before a window of 400 × 300 with one panel, from (10, 10) to (350, 200) */
final class ImGuiTestUser(val glfw: Glfw)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val screen = scope(new ImGuiTestScreen(400, 300))
  val window: GlfwWindow = scope(new GlfwWindow(glfw, "a test of Prostor", 400, 300))
  val panels: ImGuiPanels = screen.panels
  val input: ImGuiInput = new ImGuiInput(panels, window)

  def frames(count: Int)(widgets: => Unit): Unit = for (_ <- 0 until count) {
    glfw.poll()
    input.frame(dt = 1.0 / 60) {
      ImGui.setNextWindowPos(10f, 10f)
      ImGui.setNextWindowSize(340f, 190f)
      ImGui.begin("panel")
      widgets
      ImGui.end()
    }
  }

  def click(x: Double, y: Double)(widgets: => Unit): Unit = {
    frames(2)(widgets)
    enter(window, isInside = true)
    move(window, x, y)
    frames(2)(widgets)
    button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
    frames(2)(widgets)
    button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
    frames(2)(widgets)
  }

  def tap(code: Int)(widgets: => Unit): Unit = {
    key(window, code, GLFW_PRESS)
    frames(2)(widgets)
    key(window, code, GLFW_RELEASE)
    frames(2)(widgets)
  }

  override def close(): Unit = {
    input.close()
    scope.close()
  }
}
