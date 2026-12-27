package me.kright.prostor.editor

import imgui.ImGui
import me.kright.prostor.scenefile.Layout

import java.util.Objects

/** Fields of ImGui by which a scene is changed: while one is under way it is a preview, and each time is one step of undo. */
private[editor] final class PanelNumbers(scene: EditedScene) {
  private val value = new Array[Double](1)
  /** as it is while a number is under way */
  private var held: Layout | Null = null
  private var step = ""
  /** an item of this frame is under way */
  private var isActive = false

  /** once a frame around all fields, within a window of ImGui */
  def drawAll(fields: => Unit): Unit = {
    isActive = false
    fields
    if (held != null && !isActive) {
      held = null
      scene.preview(scene.layout)
    }
  }

  /** @param format  of the value and its unit
   *  @param isMixed it is of several, and they have not all the same
   *  @param change  the scene with another value */
  def number(name: String, now: Double, speed: Double, format: String, whose: String, isMixed: Boolean = false)(change: Double => Layout): Unit = {
    value(0) = now
    val isChanged = ImGui.dragScalar(name, value, speed.toFloat, 0.0, 0.0, if (isMixed) s"$format, mixed" else format)
    val next = value(0)
    follow(s"$name of $whose", isChanged)(change(next))
  }

  /** What the last item of ImGui has done. The step begins with what is in the file and not with what was typed.
   *
   * @param step its name
   * @param next the scene with it */
  def follow(step: String, isChanged: Boolean)(next: => Layout): Unit = {
    if (isChanged) {
      val changed = next
      held = changed
      this.step = step
      scene.preview(changed)
    }
    isActive ||= ImGui.isItemActive
    if (ImGui.isItemDeactivatedAfterEdit) settle()
  }

  /** what is under way is the step, also for fields that are drawn no more */
  def settle(): Unit = {
    val last = held
    held = null
    // Esc gives the number back, and that is an edit for ImGui
    if (last != null) { if (isAsBefore(last)) scene.preview(scene.layout) else scene.put(last, step) }
  }

  private def isAsBefore(layout: Layout): Boolean =
    layout.things == scene.layout.things && layout.models == scene.layout.models && Objects.equals(layout.sky, scene.layout.sky)

  /** what is one click */
  def put(step: String, next: Layout): Unit = scene.put(next, step)
}


private[editor] object PanelNumbers {
  def rounded(value: Double, inOne: Double): Double = Math.rint(value * inOne) / inOne + 0.0
}
