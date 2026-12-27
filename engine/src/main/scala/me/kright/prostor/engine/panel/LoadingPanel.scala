package me.kright.prostor.engine.panel

import me.kright.prostor.engine.{ProstorApp, given}
import imgui.ImGui
import imgui.flag.{ImGuiCond, ImGuiWindowFlags}

/** What is loaded and how far it is, in the middle of the middle display, while there is something to wait for. A program that wants another picture has the
 * numbers in `app.loading`. */
final class LoadingPanel(app: ProstorApp, title: String) {
  def this(app: ProstorApp) = this(app, app.title)

  /** between `nextFrame` and `draw`
   *
   * @param isAlone nothing else is seen: the world is not ready to be shown */
  def draw(isAlone: Boolean = false): Unit = {
    val name = app.loading.name
    if (name != null) {
      app.requirePanels("a LoadingPanel")
      if (isAlone) {
        val size = ImGui.getIO.getDisplaySize
        ImGui.getBackgroundDrawList.addRectFilled(0f, 0f, size.x, size.y, ImGui.getColorU32(0f, 0f, 0f, 1f))
      }
      val area = app.middleDisplay
      ImGui.setNextWindowPos(area.x + area.width * 0.5f, area.y + area.height * 0.5f, ImGuiCond.Always, 0.5f, 0.5f)
      ImGui.setNextWindowSize(Math.min(ImGui.getFontSize * 28f, area.width * 0.9f), height)
      if (ImGui.begin("prostor/loading", LoadingPanel.flags)) show(name)
      ImGui.end()
    }
  }

  /** known at once: ImGui hides a window whose size it has to find for a frame, and the first picture of a program would be empty */
  private def height: Float = {
    val style = ImGui.getStyle
    2 * style.getWindowPaddingY + ImGui.getFontSize * (LoadingPanel.titleSize + 1) + 2 * style.getItemSpacingY + ImGui.getFrameHeight
  }

  private def show(name: String): Unit = {
    // `pushFont` multiplies by the scale of the monitor, which `getFontSize` has already
    ImGui.pushFont(ImGui.getFont, ImGui.getFontSize / ImGui.getStyle.getFontScaleDpi * LoadingPanel.titleSize)
    ImGui.textUnformatted(title)
    ImGui.popFont()
    ImGui.textUnformatted(name)
    ImGui.progressBar(app.loading.share.toFloat, -1f, 0f, s"${app.loading.done} / ${app.loading.total}")
  }
}


private object LoadingPanel {
  /** of the font of all else */
  private inline val titleSize = 1.6f
  private val flags = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoInputs | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoFocusOnAppearing |
    ImGuiWindowFlags.NoNav
}
