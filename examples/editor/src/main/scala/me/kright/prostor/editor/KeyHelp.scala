package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.{ImGuiCond, ImGuiWindowFlags}
import imgui.`type`.ImBoolean

/** The page of help: the [[KeyTable]], menu by menu. */
private[editor] final class KeyHelp(keys: KeyTable) {
  private val isShown = new ImBoolean(false)

  def isOpen: Boolean = isShown.get

  def turn(): Unit = isShown.set(!isShown.get)

  /** between `nextFrame` and `draw` */
  def draw(): Unit = if (isShown.get) {
    val letter = ImGui.getFontSize.toFloat
    val screen = ImGui.getIO.getDisplaySize
    ImGui.setNextWindowPos(screen.x / 2, screen.y / 2, ImGuiCond.Appearing, 0.5f, 0.5f)
    ImGui.setNextWindowSize(Math.min(KeyHelp.width * letter, screen.x), Math.min(KeyHelp.height * letter, screen.y), ImGuiCond.Appearing)
    if (ImGui.begin("Keys", isShown, ImGuiWindowFlags.NoSavedSettings)) {
      for (menu <- EditorMenu.values) {
        ImGui.separatorText(menu.toString)
        for (part <- keys.parts if part.menu == menu; row <- part.rows if row.keys.nonEmpty) {
          ImGui.textUnformatted(row.keys)
          ImGui.sameLine(KeyHelp.names * letter)
          ImGui.textWrapped(row.name)
        }
      }
    }
    ImGui.end()
  }
}


private object KeyHelp {
  /** in heights of a letter */
  private inline val width = 48f
  private inline val height = 36f
  private inline val names = 17f
}
