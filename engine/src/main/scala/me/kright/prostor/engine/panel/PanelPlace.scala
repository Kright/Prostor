package me.kright.prostor.engine.panel

import me.kright.prostor.engine.ProstorApp
import imgui.ImGui
import imgui.flag.ImGuiCond

/** Where a panel opens, on the middle one of three monitors. It stays where the user drags it, until the middle is elsewhere: when the window goes over three monitors or comes back. */
final class PanelPlace(app: ProstorApp) {
  private var lastX = PanelPlace.nowhere

  /** Before `ImGui.begin`, in pixels of the window from the top left corner of [[AppMonitors.panelArea]].
   *
   * @param height 0 for that of what the panel holds, turn by turn, down to the edge of the window at most; its width stays then too */
  def next(x: Float, y: Float, width: Float, height: Float): Unit = {
    val left = app.monitors.panelArea.x
    val condition = if (lastX == PanelPlace.nowhere || lastX == left) ImGuiCond.FirstUseEver else ImGuiCond.Always
    lastX = left
    ImGui.setNextWindowPos(left + x, y, condition)
    if (height > 0) ImGui.setNextWindowSize(width, height, condition)
    else {
      ImGui.setNextWindowSizeConstraints(width, 0f, width, Math.max(app.monitors.panelArea.height - y, 1f))
      ImGui.setNextWindowSize(width, 0f, ImGuiCond.Always)
    }
  }
}


private object PanelPlace {
  private inline val nowhere = -1
}
