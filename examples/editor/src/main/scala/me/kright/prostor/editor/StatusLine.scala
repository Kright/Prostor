package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.{ImGuiCond, ImGuiWindowFlags}

/** The line at the bottom: what is under way; else what was done or refused last, for some seconds; else what a beginner has to know. */
private[editor] final class StatusLine {
  private var told = ""
  private var left = 0.0

  private var shown = ""

  /** what is seen now */
  def text: String = shown

  def tell(text: String): Unit = {
    told = text
    left = StatusLine.seconds
  }

  /** between `nextFrame` and `draw`
   *
   * @param dt      seconds since the frame before
   * @param usual   when there is nothing else to say
   * @param isDoing it comes before what was told */
  def draw(dt: Double, usual: String, isDoing: Boolean): Unit = {
    left -= dt
    shown = if (isDoing || left <= 0) usual else told
    ImGui.setNextWindowPos(0f, ImGui.getIO.getDisplaySizeY, ImGuiCond.Always, 0f, 1f)
    if (ImGui.begin("editor/status", StatusLine.flags)) ImGui.textUnformatted(text)
    ImGui.end()
  }
}


private object StatusLine {
  private inline val seconds = 6.0
  private val flags = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoInputs | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoFocusOnAppearing |
    ImGuiWindowFlags.NoNav | ImGuiWindowFlags.AlwaysAutoResize
}
