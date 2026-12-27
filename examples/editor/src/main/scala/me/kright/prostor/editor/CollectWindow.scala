package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.{ImGuiCond, ImGuiWindowFlags}

/** How far a [[SceneCollector]] is, and how it has ended until that is read: a copy of many gigabytes ends when nobody looks. */
private[editor] final class CollectWindow(collector: SceneCollector) {
  /** so many ends were read and closed */
  private var read = 0
  private var wasUnder = false

  def isOpen: Boolean = collector.isGoingOn || collector.endings > read

  /** the mouse is over its button */
  def isButtonUnder: Boolean = wasUnder

  /** between `nextFrame` and `draw` */
  def draw(): Unit = {
    wasUnder = false
    if (isOpen) {
      val letter = ImGui.getFontSize.toFloat
      val screen = ImGui.getMainViewport
      ImGui.setNextWindowPos(screen.getWorkCenterX, screen.getWorkPosY + screen.getWorkSizeY - 3 * letter, ImGuiCond.Always, 0.5f, 1f)
      ImGui.setNextWindowSize(Math.min(CollectWindow.width * letter, screen.getWorkSizeX), 0f, ImGuiCond.Always)
      if (ImGui.begin("editor/collect", CollectWindow.flags)) {
        if (!collector.isGoingOn && collector.hasFailed) SidePanel.warn(collector.text) else ImGui.textWrapped(collector.text)
        val button = 6 * letter
        if (collector.isGoingOn) {
          ImGui.progressBar(collector.share.toFloat, ImGui.getContentRegionAvailX - button - ImGui.getStyle.getItemSpacingX, 0f)
          ImGui.sameLine()
          if (ImGui.button("Stop", button, 0f)) collector.stop()
        } else if (ImGui.button("Close", button, 0f)) read = collector.endings
        wasUnder = ImGui.isItemHovered
      }
      ImGui.end()
    }
  }
}


private object CollectWindow {
  /** in heights of a letter */
  private inline val width = 34f
  private val flags = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoFocusOnAppearing | ImGuiWindowFlags.NoNav | ImGuiWindowFlags.NoMove
}
