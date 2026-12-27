package me.kright.prostor.inspector

import imgui.ImGui
import imgui.flag.ImGuiSliderFlags

/** Which values are black and which are white: found in each image, until they are [[set]] or dragged with the mouse.
 *
 * @param unit  what they are measured in
 * @param least of what can be dragged */
final class ImageRange private[inspector](val unit: String, least: Double, startFrom: Double, startTo: Double) {
  // of ImGui
  private val low, high = new Array[Float](1)
  set(startFrom, startTo)
  /** by what the image holds now */
  var isAutomatic = true

  def from: Double = low(0)

  def to: Double = high(0)

  def set(from: Double, to: Double): Unit = {
    require(from >= least && from < to, s"a range from $from to $to $unit")
    low(0) = from.toFloat
    high(0) = to.toFloat
    isAutomatic = false
  }

  private[inspector] def draw(): Unit = {
    if (ImGui.checkbox("auto", isAutomatic)) isAutomatic = !isAutomatic
    if (isAutomatic) return

    ImGui.sameLine()
    // `raw` stands behind it
    ImGui.setNextItemWidth(-9f * ImGui.getFontSize)
    val speed = Math.max(high(0) - low(0), 1e-6f) * 0.005f
    ImGui.dragFloatRange2(unit, low, high, speed, least.toFloat, ImageRange.most, "%.5g", "%.5g", ImGuiSliderFlags.NoRoundToFormat)
  }
}


private object ImageRange {
  private inline val most = 1e9f
}
