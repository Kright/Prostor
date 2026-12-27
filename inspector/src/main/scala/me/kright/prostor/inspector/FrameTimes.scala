package me.kright.prostor.inspector

import imgui.ImGui
import imgui.flag.{ImGuiTableColumnFlags, ImGuiTableFlags, ImGuiTreeNodeFlags}
import me.kright.prostor.vulkan.VulkanFrameHistory

import scala.collection.immutable.ArraySeq

/** What frames take, for a panel of the program. The owner of the queue. */
final class FrameTimes(history: VulkanFrameHistory) {
  private val periods = new FramePlot("period", history.capacity)
  private val gpu = new FramePlot("GPU", history.capacity)
  private val means = new FrameMeans
  /** the last frame that is counted; the first of all has no period */
  private var countedNumber = 1L
  private var refreshedNs = 0L

  /** as they are shown now */
  def rows: ArraySeq[FrameTimesRow] = means.rows

  /** between `ImGui.begin` and `ImGui.end` */
  def draw(): Unit = {
    count()
    if (!means.isEmpty && (rows.isEmpty || System.nanoTime() - refreshedNs > FrameTimes.refreshNs)) {
      means.refresh()
      refreshedNs = System.nanoTime()
    }
    ImGui.textUnformatted(means.pace)
    ImGui.textUnformatted(means.parts)
    val height = ImGui.getFrameHeight * 2f
    periods.draw(ImGui.getContentRegionAvailX, height)
    gpu.draw(ImGui.getContentRegionAvailX, height)
    drawTree()
  }

  /** the frames done since the last time */
  private def count(): Unit = {
    var i = 0
    while (i < history.length) {
      val frame = history(i)
      if (frame.number > countedNumber) {
        periods.add(frame.periodNs)
        gpu.add(frame.gpuNs)
        means.add(frame)
        countedNumber = frame.number
      }
      i += 1
    }
  }

  private def drawTree(): Unit = if (ImGui.beginTable("rows", 4, ImGuiTableFlags.RowBg | ImGuiTableFlags.BordersInnerV)) {
    val number = ImGui.calcTextSizeX("0000.000")
    ImGui.tableSetupColumn("a mean frame, ms", ImGuiTableColumnFlags.WidthStretch)
    ImGui.tableSetupColumn("CPU", ImGuiTableColumnFlags.WidthFixed, number)
    ImGui.tableSetupColumn("GPU", ImGuiTableColumnFlags.WidthFixed, number)
    ImGui.tableSetupColumn("copied", ImGuiTableColumnFlags.WidthFixed, ImGui.calcTextSizeX("000.0 kB"))
    ImGui.tableHeadersRow()
    drawRows(rows)
    ImGui.endTable()
  }

  private def drawRows(rows: ArraySeq[FrameTimesRow]): Unit = {
    var i = 0
    while (i < rows.length) {
      val row = rows(i)
      ImGui.tableNextRow()
      ImGui.tableNextColumn()
      val isOpen = ImGui.treeNodeEx(row.label, if (row.inside.isEmpty) FrameTimes.leaf else FrameTimes.branch)
      NumberText.drawRight(row.cpu)
      NumberText.drawRight(row.gpu)
      NumberText.drawRight(row.copied)
      if (isOpen) {
        drawRows(row.inside)
        ImGui.treePop()
      }
      i += 1
    }
  }
}


object FrameTimes {
  /** faster than this nobody reads */
  private inline val refreshNs = 500_000_000L

  private inline val branch = ImGuiTreeNodeFlags.DefaultOpen | ImGuiTreeNodeFlags.SpanAllColumns
  private inline val leaf = ImGuiTreeNodeFlags.Leaf | ImGuiTreeNodeFlags.SpanAllColumns
}
