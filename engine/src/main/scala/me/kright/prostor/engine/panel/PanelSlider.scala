package me.kright.prostor.engine.panel

import imgui.ImGui

/** A number of a panel that is dragged.
 *
 * @param format of ImGui, `%.0f m` */
private[engine] final class PanelSlider(name: String, from: Double, to: Double, format: String) {
  private val number = new Array[Float](1)

  /** @param shown in place of the number, `18:24` */
  def draw(value: Double, shown: String = format)(ask: Double => Unit): Unit = {
    number(0) = value.toFloat
    if (ImGui.sliderFloat(name, number, from.toFloat, to.toFloat, shown)) ask(Math.clamp(number(0).toDouble, from, to))
  }
}
