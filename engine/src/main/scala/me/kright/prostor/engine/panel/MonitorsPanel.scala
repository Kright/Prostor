package me.kright.prostor.engine.panel

import imgui.ImGui
import me.kright.prostor.engine.{ProstorApp, given}
import me.kright.prostor.monitors.RigPanel
import me.kright.prostor.tone.{MonitorChart, Tone}

/** The screen of an app: its `RigPanel` with the field of view, whose numbers go into the settings, and rings and lines over all displays to set them by. They are seen by a program that looks by an
 * angle or by `app.rig`; one with `Displays` or an [[OrbitCamera]] of its own looks as it likes. */
final class MonitorsPanel(app: ProstorApp) {
  private val numbers = new RigPanel(app.monitors.desk)
  /** made when it is first asked for */
  private var chart: MonitorChart | Null = null
  /** of the program, while the chart is there */
  private var toneBefore: Tone | Null = null

  /** inside a window of ImGui, between `nextFrame` and `draw` */
  def draw(): Unit = {
    val monitors = app.monitors
    val (rig, spread) = (monitors.rigOf(app.settings), monitors.spread)
    val fovY = monitors.usualFovY
    val told = numbers.draw(rig, app.canvas.images.windows, if (fovY == 0) null else fovY, monitors.isOverThree)
    if (told != rig) monitors.rig = told
    if (monitors.spread != spread) monitors.keep(monitors.spread)
    if (ImGui.checkbox("test pattern", showsChart)) showsChart = !showsChart
    ImGui.setItemTooltip("rings and lines over all monitors: round and straight when the numbers are right")
  }

  def showsChart: Boolean = chart != null && (app.canvas.tone eq chart)

  def showsChart_=(isShown: Boolean): Unit = if (isShown != showsChart) {
    if (isShown) {
      import app.given
      if (chart == null) chart = app.scope(new MonitorChart(app.glsl))
      toneBefore = app.canvas.tone
      app.canvas.tone = chart.nn
    } else app.canvas.tone = toneBefore.nn
  }
}
