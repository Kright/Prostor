package me.kright.prostor.editor

import imgui.ImGui
import imgui.`type`.{ImBoolean, ImString}
import imgui.flag.{ImGuiCond, ImGuiInputTextFlags, ImGuiWindowFlags}

/** What the owner has to know of an open [[AgentDoor]]: who may come in, and the line for Claude Code, to be copied. */
private[editor] final class DoorWindow(door: AgentDoor) {
  private val isShown = new ImBoolean(false)
  private var isCopied = false

  def isOpen: Boolean = isShown.get && door.isOpen

  def show(): Unit = {
    isShown.set(true)
    isCopied = false
  }

  /** between `nextFrame` and `draw` */
  def draw(): Unit = {
    val command = door.command
    if (isShown.get && command != null) {
      val letter = ImGui.getFontSize.toFloat
      val screen = ImGui.getMainViewport
      ImGui.setNextWindowPos(screen.getWorkCenterX, screen.getWorkPosY + 0.3f * screen.getWorkSizeY, ImGuiCond.Appearing, 0.5f, 0.5f)
      ImGui.setNextWindowSize(Math.min(DoorWindow.width * letter, screen.getWorkSizeX), 0f, ImGuiCond.Appearing)
      if (ImGui.begin("Remote, a door for an agent", isShown, ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoCollapse)) {
        ImGui.textWrapped("It is open: any program of this machine may look at what is here, and build in a scene; each change is a step of undo.")
        ImGui.spacing()
        ImGui.textWrapped("To tell Claude Code of it, once for all starts, in a terminal:")
        ImGui.setNextItemWidth(-(5f * letter + ImGui.getStyle.getItemSpacingX))
        ImGui.inputText("##command", new ImString(command), ImGuiInputTextFlags.ReadOnly | ImGuiInputTextFlags.AutoSelectAll)
        ImGui.sameLine()
        if (ImGui.button(if (isCopied) "copied" else "Copy", 5f * letter, 0f)) {
          ImGui.setClipboardText(command)
          isCopied = true
        }
        ImGui.spacing()
        ImGui.textDisabled("It is shut in the menu Edit, and at the end of the editor.")
      }
      ImGui.end()
    }
  }
}


private object DoorWindow {
  /** in heights of a letter */
  private inline val width = 46f
}
