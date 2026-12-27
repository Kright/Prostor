package me.kright.prostor.inspector

import imgui.ImGui

import java.math.{BigDecimal, MathContext}

private[inspector] object NumberText {
  /** not by `String.format`: it takes 20 µs when called so seldom, and there are a hundred numbers */
  def of(value: Double, digits: Int): String = BigDecimal.valueOf(Math.round(value * Math.pow(10, digits)), digits).toPlainString.nn

  /** with a dash for a time nobody knows */
  def ms(ns: Long): String = if (ns < 0) "-" else of(ns * 1e-6, digits = 3)

  def counted(count: Long, one: String, many: String): String = if (count == 1) s"1 $one" else s"$count $many"

  /** four digits */
  def short(value: Double): String = {
    if (java.lang.Double.isFinite(value)) BigDecimal.valueOf(value).round(new MathContext(4)).stripTrailingZeros.toPlainString.nn
    else value.toString
  }

  /** in the next column of a table, at its right edge */
  def drawRight(text: String): Unit = {
    ImGui.tableNextColumn()
    ImGui.setCursorPosX(ImGui.getCursorPosX + Math.max(0f, ImGui.getContentRegionAvailX - ImGui.calcTextSizeX(text)))
    ImGui.textUnformatted(text)
  }
}
