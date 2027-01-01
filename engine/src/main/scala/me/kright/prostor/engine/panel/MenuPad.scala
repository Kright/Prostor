package me.kright.prostor.engine.panel

import imgui.ImGui
import imgui.flag.{ImGuiBackendFlags, ImGuiConfigFlags, ImGuiKey}
import me.kright.prostor.engine.Gamepad
import org.lwjgl.glfw.GLFW.*

/** Hands a gamepad to your menu of ImGui: the cross goes from one thing to the next, A takes it, and with a slider taken the cross moves it; B lets it go. Start opens the menu and closes it. */
final class MenuPad(pad: Gamepad) {
  /** ImGui may have some down, to be let go once the menu is closed. While it is closed ImGui is not asked: a program without panels has none. */
  private var holdsKeys = false

  /** Between `nextFrame` and the menu.
   *
   * @return whether the menu is open now */
  def turn(isOpen: Boolean): Boolean = {
    val isOpenNow = isOpen != pad.wasPressed(GLFW_GAMEPAD_BUTTON_START)
    if (isOpenNow || holdsKeys) {
      val io = ImGui.getIO
      io.addConfigFlags(ImGuiConfigFlags.NavEnableGamepad)
      io.addBackendFlags(ImGuiBackendFlags.HasGamepad)
      for ((button, key) <- MenuPad.keys) io.addKeyEvent(key, isOpenNow && pad.isDown(button))
    }
    holdsKeys = isOpenNow
    // the cross goes over the panel that has the focus
    if (isOpenNow && !isOpen) ImGui.setNextWindowFocus()
    isOpenNow
  }
}


private object MenuPad {
  private val keys = Array(
    GLFW_GAMEPAD_BUTTON_DPAD_UP -> ImGuiKey.GamepadDpadUp, GLFW_GAMEPAD_BUTTON_DPAD_DOWN -> ImGuiKey.GamepadDpadDown,
    GLFW_GAMEPAD_BUTTON_DPAD_LEFT -> ImGuiKey.GamepadDpadLeft, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT -> ImGuiKey.GamepadDpadRight,
    GLFW_GAMEPAD_BUTTON_A -> ImGuiKey.GamepadFaceDown, GLFW_GAMEPAD_BUTTON_B -> ImGuiKey.GamepadFaceRight)
}
