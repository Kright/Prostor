package me.kright.prostor.examples.sounds

import imgui.ImGui
import me.kright.prostor.acoustics.Ears

import scala.collection.immutable.ArraySeq

/** What a player tells of the sound, as two rows of a menu of ImGui, or three where there are walls.
 *
 * @param buses to be made louder or softer, `master` too */
final class SoundRows(sound: DemoSound, buses: ArraySeq[String]) {
  private val percent = new Array[Int](1)

  /** @param column where the second word of a row begins, in heights of a letter */
  def draw(column: Float): Unit = {
    begin("you listen by", column)
    for (ears <- SoundRows.ears) {
      if (ImGui.radioButton(ears.name, sound.ears == ears.ears)) sound.ears = ears.ears
      ImGui.setItemTooltip(ears.hint)
      ImGui.sameLine()
    }
    ImGui.newLine()
    if (sound.hasWalls) {
      begin("walls", column)
      for (walls <- SoundRows.walls) {
        if (ImGui.radioButton(walls.name, sound.hearsWalls == walls.areHeard)) sound.hearsWalls = walls.areHeard
        ImGui.setItemTooltip(walls.hint)
        ImGui.sameLine()
      }
      ImGui.newLine()
    }
    begin("how loud", column)
    for (bus <- buses) {
      percent(0) = Math.round(100 * sound.world.settings.volume(bus)).toInt
      ImGui.setNextItemWidth(8f * ImGui.getFontSize)
      if (ImGui.sliderInt(s"###volume $bus", percent, 0, 100, s"${if (bus == "master") "all" else bus} %d %%")) sound.world.settings = sound.world.settings.withVolume(bus, Math.clamp(percent(0), 0, 100) / 100.0)
      ImGui.sameLine()
    }
    ImGui.newLine()
    val refusal = sound.refusal
    if (refusal != null) ImGui.textDisabled(refusal)
    // not at each step of a slider that is dragged
    if (!ImGui.isAnyItemActive) sound.keep()
  }

  private def begin(name: String, column: Float): Unit = {
    ImGui.alignTextToFramePadding()
    ImGui.textDisabled(name)
    ImGui.sameLine(column * ImGui.getFontSize)
  }
}


private object SoundRows {
  private val ears = ArraySeq(
    (ears = Ears.Speakers, name = "loudspeakers", hint = "two of them, before you"),
    (ears = Ears.Headphones, name = "headphones", hint = "what is behind you is heard behind, and what is above, above"))
  private val walls = ArraySeq(
    (areHeard = true, name = "heard", hint = "a street rings, and who goes behind a house is dull"),
    (areHeard = false, name = "not heard", hint = "as on an open field"))
}
