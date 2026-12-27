package me.kright.prostor.imgui

import imgui.ImGui
import imgui.callback.{ImStrConsumer, ImStrSupplier}
import imgui.flag.{ImGuiBackendFlags, ImGuiKey, ImGuiMouseCursor}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glfw.GlfwWindow
import org.lwjgl.glfw.*
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.{Callback, CallbackI}
import org.lwjgl.system.MemoryUtil.NULL

/** The keys, the mouse, the letters and the clipboard of a window for the panels, and their cursors for the window. It stands before the callbacks
 * of the window and calls them first, until it is closed: before the window and in the reverse order, if there are others like it. */
final class ImGuiInput(val panels: ImGuiPanels, val window: GlfwWindow) extends AutoCloseable {
  private val scope = new CloseableScope
  private val io = panels.io
  private val cursors = scope(new ImGuiCursors(window))
  private var wasCaptured = false
  private var isClosed = false

  io.addBackendFlags(ImGuiBackendFlags.HasMouseCursors)
  io.setGetClipboardTextFn(ImGuiInput.pasted)
  io.setSetClipboardTextFn(ImGuiInput.copied)

  listen[GLFWKeyCallbackI, GLFWKeyCallback](glfwSetKeyCallback(window.handle, _)) { before => (handle, key, scancode, action, mods) =>
    before.invoke(handle, key, scancode, action, mods)
    if (action != GLFW_REPEAT) onKey(key, isDown = action == GLFW_PRESS)
  }
  listen[GLFWCharCallbackI, GLFWCharCallback](glfwSetCharCallback(window.handle, _)) { before => (handle, codePoint) =>
    before.invoke(handle, codePoint)
    io.addInputCharacter(codePoint)
  }
  listen[GLFWMouseButtonCallbackI, GLFWMouseButtonCallback](glfwSetMouseButtonCallback(window.handle, _)) { before => (handle, button, action, mods) =>
    before.invoke(handle, button, action, mods)
    if (button < ImGuiInput.buttons) io.addMouseButtonEvent(button, action == GLFW_PRESS)
  }
  listen[GLFWCursorPosCallbackI, GLFWCursorPosCallback](glfwSetCursorPosCallback(window.handle, _)) { before => (handle, x, y) =>
    before.invoke(handle, x, y)
    if (!window.mouse.isCaptured) tellPlace()
  }
  listen[GLFWCursorEnterCallbackI, GLFWCursorEnterCallback](glfwSetCursorEnterCallback(window.handle, _)) { before => (handle, isInside) =>
    before.invoke(handle, isInside)
    if (!isInside) tellAway()
  }
  listen[GLFWScrollCallbackI, GLFWScrollCallback](glfwSetScrollCallback(window.handle, _)) { before => (handle, x, y) =>
    before.invoke(handle, x, y)
    io.addMouseWheelEvent(x.toFloat, y.toFloat)
  }
  listen[GLFWWindowFocusCallbackI, GLFWWindowFocusCallback](glfwSetWindowFocusCallback(window.handle, _)) { before => (handle, isFocused) =>
    before.invoke(handle, isFocused)
    io.addFocusEvent(isFocused)
  }

  /** [[ImGuiPanels.frame]] of the size of the window, after `Glfw.poll`
   *
   * @param dt seconds since the frame before */
  inline def frame(dt: Double)(inline body: Unit): Unit = {
    begin()
    panels.frame(window.width, window.height, dt)(body)
    showCursor()
  }

  /** the step of [[frame]], which is inline */
  def begin(): Unit = {
    val isCaptured = window.mouse.isCaptured
    if (isCaptured != wasCaptured) {
      wasCaptured = isCaptured
      if (isCaptured) tellAway() else tellPlace()
    }
  }

  /** the last step of [[frame]] */
  def showCursor(): Unit = if (!window.mouse.isCaptured) cursors.show(if (panels.wantsMouse) ImGui.getMouseCursor else ImGuiMouseCursor.Arrow)

  /** before the window, else it is refused */
  override def close(): Unit = if (!isClosed) {
    window.requireOpen()
    isClosed = true
    scope.close()
  }

  private def onKey(key: Int, isDown: Boolean): Unit = {
    val keys = window.keys
    io.addKeyEvent(ImGuiKey.ImGuiMod_Ctrl, keys.isDown(GLFW_KEY_LEFT_CONTROL) || keys.isDown(GLFW_KEY_RIGHT_CONTROL))
    io.addKeyEvent(ImGuiKey.ImGuiMod_Shift, keys.isDown(GLFW_KEY_LEFT_SHIFT) || keys.isDown(GLFW_KEY_RIGHT_SHIFT))
    io.addKeyEvent(ImGuiKey.ImGuiMod_Alt, keys.isDown(GLFW_KEY_LEFT_ALT) || keys.isDown(GLFW_KEY_RIGHT_ALT))
    io.addKeyEvent(ImGuiKey.ImGuiMod_Super, keys.isDown(GLFW_KEY_LEFT_SUPER) || keys.isDown(GLFW_KEY_RIGHT_SUPER))
    val ofImGui = ImGuiKeys.of(key)
    if (ofImGui != ImGuiKey.None) io.addKeyEvent(ofImGui, isDown)
  }

  private def tellPlace(): Unit = io.addMousePosEvent(window.mouse.x.toFloat, window.mouse.y.toFloat)

  private def tellAway(): Unit = io.addMousePosEvent(-Float.MaxValue, -Float.MaxValue)

  /** @param set  one of `glfwSet…Callback`: gives what was there
   * @param make a callback that calls the one before it, which the window has set */
  private def listen[I <: CallbackI, C <: Callback & I](set: (I | Null) => C | Null)(make: C => I): Unit = {
    val before = set(null).nn
    set(make(before))
    scope[AutoCloseable] { () =>
      val own = set(before)
      if (own != null) own.free()
    }
  }
}


private object ImGuiInput {
  /** that ImGui knows */
  private inline val buttons = 5

  // GLFW has one clipboard for all windows, and the binding one pair of these for all contexts
  private val pasted = new ImStrSupplier {
    override def get(): String = {
      val text = glfwGetClipboardString(NULL)
      if (text == null) "" else text
    }
  }
  private val copied = new ImStrConsumer {
    override def accept(text: String): Unit = glfwSetClipboardString(NULL, text)
  }
}
