package me.kright.prostor.inspector

import imgui.flag.ImGuiMouseButton
import imgui.{ImDrawList, ImGui}

/** The passes of a frame side by side, each as wide as its part of the GPU time: where the time goes, and a way to a card that is far away. */
private[inspector] final class FrameGraphStrip(graph: FrameGraph) {
  private val draws = new ImDrawList(0L)

  /** @return the pass that is clicked; null for none */
  def draw(chosen: FrameGraphCard | Null): FrameGraphPass | Null = {
    val passes = graph.passes
    val (letter, wide) = (ImGui.getFontSize.toFloat, Math.max(ImGui.getContentRegionAvailX, 32f))
    val high = FrameGraphStrip.height * letter
    ImGui.invisibleButton("strip", wide, high)
    draws.ptr = ImGui.getWindowDrawList.ptr
    val (left, top) = (ImGui.getItemRectMinX, ImGui.getItemRectMinY)
    val isHovered = ImGui.isItemHovered
    val sum = passes.iterator.map(pass => Math.max(pass.gpuNs, 0L)).sum
    // of so little time that it could not be seen
    val least = Math.min(FrameGraphStrip.least, wide / Math.max(passes.length, 1))
    val rest = wide - least * passes.length

    var clicked: FrameGraphPass | Null = null
    var x = left
    var i = 0
    while (i < passes.length) {
      val pass = passes(i)
      val right = x + least + (if (sum > 0) rest * Math.max(pass.gpuNs, 0L) / sum else 0f)
      draws.addRectFilled(x, top, Math.max(right - 1, x + 1), top + high, FrameGraphColors.ofShare(pass.share))
      if (ImGui.calcTextSizeX(pass.path) < right - x - letter / 2) draws.addText(x + letter / 4, top + (high - letter) / 2, FrameGraphColors.text, pass.path)
      if (chosen != null && chosen.passes.contains(pass)) draws.addRectFilled(x, top + high - 3, Math.max(right - 1, x + 1), top + high, FrameGraphColors.chosen)
      if (isHovered && ImGui.getMousePosX >= x && ImGui.getMousePosX < right) {
        ImGui.setTooltip(s"${pass.path}: ${NumberText.ms(pass.gpuNs)} ms of the GPU")
        if (ImGui.isMouseClicked(ImGuiMouseButton.Left)) clicked = pass
      }
      x = right
      i += 1
    }
    clicked
  }
}


private object FrameGraphStrip {
  /** in heights of a letter */
  private inline val height = 1.4f
  /** of a pass, in pixels */
  private inline val least = 3f
}
