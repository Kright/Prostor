package me.kright.prostor.monitors

import me.kright.prostor.imgui.ImGuiPanels

/** another process of [[RigPanelSuite]]: a library of ImGui is loaded once in one */
object RigPanelProbe {
  def main(args: Array[String]): Unit = {
    ImGuiPanels.refuse("no panels are made yet")
    new RigPanel(null)
    println("made")
  }
}
