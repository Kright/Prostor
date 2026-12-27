package me.kright.prostor.monitors

import imgui.ImGui
import imgui.`type`.ImFloat

/** A number of a panel, to be found by a slider, by coarse and fine steps, or typed: `-- - slider + ++ field name`.
 *
 * @param hint     what it is, under the mouse
 * @param unit     metres or radians in one of what is shown, of which `least` and the other numbers are too
 * @param fine     of `-` and `+`, which go on while they are held
 * @param coarse   of `--` and `++` */
private[monitors] final class NumberRow(name: String, hint: String, unit: Double, least: Double, greatest: Double, fine: Double, coarse: Double) {
  private val slid = new Array[Float](1)
  private val typed = new ImFloat
  /** digit by digit a number would pass through others on its way, so it is taken when the field is left */
  private var isTyping = false

  /** @return the number as it is now, `value` itself unless the player has changed it */
  def draw(value: Double): Double = {
    val shown = value / unit
    var asked = shown
    val gap = 0.25f * ImGui.getFontSize
    ImGui.pushID(name)
    ImGui.pushButtonRepeat(true)
    if (step("--", coarse)) asked -= coarse
    ImGui.sameLine(0f, gap)
    if (step("-", fine)) asked -= fine
    ImGui.sameLine(0f, gap)
    slid(0) = shown.toFloat
    ImGui.setNextItemWidth(9f * ImGui.getFontSize)
    if (ImGui.sliderFloat("##slider", slid, least.toFloat, greatest.toFloat, "")) asked = slid(0)
    ImGui.setItemTooltip(hint)
    ImGui.sameLine(0f, gap)
    if (step("+", fine)) asked += fine
    ImGui.sameLine(0f, gap)
    if (step("++", coarse)) asked += coarse
    ImGui.popButtonRepeat()

    ImGui.sameLine(0f, gap)
    if (!isTyping) typed.set(asked.toFloat)
    ImGui.setNextItemWidth(4f * ImGui.getFontSize)
    ImGui.inputFloat("##field", typed, 0f, 0f, "%.1f")
    if (ImGui.isItemDeactivatedAfterEdit() && typed.get.isFinite) asked = typed.get
    isTyping = ImGui.isItemActive
    ImGui.setItemTooltip("click and type")
    ImGui.sameLine()
    ImGui.textUnformatted(name)
    ImGui.setItemTooltip(hint)
    ImGui.popID()
    // widgets have it as a Float
    if (asked.toFloat == shown.toFloat) value else Math.clamp(asked, least, greatest) * unit
  }

  private def step(sign: String, size: Double): Boolean = {
    val isPressed = ImGui.button(sign, 1.7f * ImGui.getFontSize, 0f)
    ImGui.setItemTooltip(f"by $size%.1f")
    isPressed
  }
}
