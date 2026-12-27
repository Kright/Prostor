package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.{ImGuiCol, ImGuiCond, ImGuiWindowFlags}

import java.nio.file.Path

/** The window of ImGui along the right side, under the bar and all other windows: that of the key N. It is as wide as suits the window of now, until somebody drags its edge: then it stays so, for all that is opened after too. */
private[editor] final class SidePanel {
  /** pixels; 0 while nobody has */
  private var dragged = 0f

  /** @param body texts and fields
   *  @return its width in pixels */
  def draw(body: => Unit): Double = {
    val letter = ImGui.getFontSize.toFloat
    val free = ImGui.getMainViewport
    val (screenWide, high) = (free.getWorkSizeX, free.getWorkSizeY)
    val suited = Math.min(SidePanel.width * letter, 0.5f * screenWide)
    val wide = if (dragged == 0) suited else Math.clamp(dragged, suited / 2, screenWide)
    ImGui.setNextWindowPos(screenWide, free.getWorkPosY, ImGuiCond.Always, 1f, 0f)
    ImGui.setNextWindowSizeConstraints(suited / 2, high, screenWide, high)
    ImGui.setNextWindowSize(wide, high, ImGuiCond.Always)
    if (ImGui.begin("editor/side", ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoBringToFrontOnFocus)) body
    val drawn = ImGui.getWindowWidth
    ImGui.end()
    // ImGui has moved the edge after the mouse; it cuts a part of a pixel off by itself
    if (Math.abs(drawn - wide) >= 1) dragged = drawn
    drawn
  }
}


private object SidePanel {
  /** in heights of a letter */
  private inline val width = 28f

  /** a line for any path: the folder is cut to what is left of it, and whole under the mouse */
  def name(file: Path): Unit = {
    val name = FileNames.nameOf(file)
    ImGui.textUnformatted(name)
    val isUnder = ImGui.isItemHovered()
    ImGui.sameLine()
    ImGui.textDisabled(FileNames.shortened(file.getParent.nn, Math.max(8, (ImGui.getContentRegionAvailX / ImGui.calcTextSizeX("m")).toInt)))
    if (isUnder || ImGui.isItemHovered()) ImGui.setTooltip(file.toString)
  }

  /** what a person has to mend */
  def warn(text: String): Unit = {
    ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.55f, 0.35f, 1f)
    ImGui.textWrapped(text)
    ImGui.popStyleColor()
  }
}
