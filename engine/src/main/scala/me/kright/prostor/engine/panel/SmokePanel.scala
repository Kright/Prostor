package me.kright.prostor.engine.panel

import imgui.ImGui
import me.kright.prostor.smoke.{Smoke, SmokeSettings}

import scala.collection.immutable.ArraySeq

/** The settings of smoke to be tried by hand. */
final class SmokePanel(smoke: Smoke) {
  /** inside a window of ImGui, between `nextFrame` and `draw` */
  def draw(): Unit = {
    val settings = smoke.settings
    choice("texel size, mrad", SmokePanel.texels, settings.texel * 1000)(mrad => settings.copy(texel = mrad / 1000))
    choice("depth slices", SmokePanel.slices, settings.slices)(slices => settings.copy(slices = slices))
    choice("light cell, m", SmokePanel.firstCells, settings.firstCell)(metres => settings.copy(firstCell = metres))
    choice("draw distance, m", SmokePanel.farthest, settings.farthest)(metres => settings.copy(farthest = metres))
    choice("max puffs", SmokePanel.mostPuffs, settings.mostPuffs)(most => settings.copy(mostPuffs = most))
    if (ImGui.checkbox("shadows", settings.castsShadow)) smoke.settings = settings.copy(castsShadow = !settings.castsShadow)
    if (ImGui.checkbox("light of lamps", settings.lamps)) smoke.settings = settings.copy(lamps = !settings.lamps)
    ImGui.text(s"${smoke.puffCount} puffs")
  }

  private def choice[T](name: String, offered: ArraySeq[T], chosen: T)(asked: T => SmokeSettings)(using CanEqual[T, T]): Unit =
    PanelChoice.draw(name, offered, chosen)(value => smoke.settings = asked(value))
}


private object SmokePanel {
  private val texels = ArraySeq(2.4, 3.4, 4.8, 8.5)
  private val slices = ArraySeq(16, 24, 32, 48)
  private val firstCells = ArraySeq(0.25, 0.35, 0.5)
  private val farthest = ArraySeq(280.0, 700.0, 1500.0)
  private val mostPuffs = ArraySeq(1024, 2048, 4096)
}
