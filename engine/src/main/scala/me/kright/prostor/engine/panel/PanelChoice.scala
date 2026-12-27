package me.kright.prostor.engine.panel

import imgui.ImGui

import scala.collection.immutable.ArraySeq

private[engine] object PanelChoice {
  /** a row of buttons, one for each value, after a name
   *
   * @param hint of the whole row, under the mouse; empty for none
   * @param text of a value */
  def draw[T](name: String, offered: ArraySeq[T], chosen: T, hint: String = "")(ask: T => Unit, text: T => String = (value: T) => value.toString)(using CanEqual[T, T]): Unit = {
    ImGui.beginGroup()
    ImGui.alignTextToFramePadding()
    ImGui.text(name)
    ImGui.sameLine(nameWidth * ImGui.getFontSize)
    val left = ImGui.getCursorPosX
    for (value <- offered) {
      val word = text(value)
      if (value != offered.head) ImGui.sameLine()
      if (ImGui.getContentRegionAvailX < ImGui.calcTextSizeX(word) + 1.5f * ImGui.getFrameHeight) {
        ImGui.newLine()
        ImGui.setCursorPosX(left)
      }
      if (ImGui.radioButton(s"$word##$name", value == chosen)) ask(value)
    }
    ImGui.endGroup()
    if (hint.nonEmpty) ImGui.setItemTooltip(hint)
  }

  /** in heights of a letter */
  private inline val nameWidth = 9.5f
}
