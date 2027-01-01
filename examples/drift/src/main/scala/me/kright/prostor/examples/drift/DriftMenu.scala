package me.kright.prostor.examples.drift

import imgui.ImGui
import imgui.flag.{ImGuiCond, ImGuiWindowFlags}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.panel.MenuPad
import me.kright.prostor.examples.sounds.{DemoSound, SoundRows, TuningRows}
import org.lwjgl.glfw.GLFW.GLFW_KEY_TAB

/** What a player tells of the sound, and the way out: Tab or Start of a gamepad opens it over the drive, which goes on. */
final class DriftMenu(app: ProstorApp, sound: DemoSound, heard: CarSound) {
  private val navigation = new MenuPad(app.input.pad)
  private val rows = new SoundRows(sound, CarSound.buses)
  private val numbers = new TuningRows
  private var isOpen, hasEnough = false

  /** whether the player has had enough of the drive */
  def isLeaving: Boolean = hasEnough

  /** between `nextFrame` and `draw`, before the car and the camera are told what to do: the mouse is let go while the menu is open
   *
   * @return whether the menu has the gamepad in this frame */
  def draw(): Boolean = {
    val wasOpen = isOpen
    if (app.input.wasPressed(GLFW_KEY_TAB)) isOpen = !isOpen
    isOpen = navigation.turn(isOpen)
    if (isOpen) {
      app.input.needsPointer = true
      val display = app.middleDisplay
      ImGui.setNextWindowPos(display.x + 0.5f * display.width, display.y + 0.12f * display.height, ImGuiCond.Always, 0.5f, 0f)
      if (ImGui.begin("sound", ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.AlwaysAutoResize | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings)) {
        rows.draw(DriftMenu.column)
        ImGui.separator()
        if (ImGui.button("drive on")) isOpen = false
        ImGui.sameLine()
        if (ImGui.button("leave the program")) hasEnough = true
        if (ImGui.collapsingHeader("tune the car by ear")) tune()
      }
      ImGui.end()
    }
    wasOpen || isOpen
  }

  private def tune(): Unit = {
    for (engine <- CarTuning.engines) {
      if (ImGui.radioButton(engine.name, heard.tuning.engine == engine.sound)) heard.tuning = heard.tuning.copy(engine = engine.sound)
      ImGui.sameLine()
    }
    ImGui.newLine()
    if (ImGui.beginChild("numbers", 24f * ImGui.getFontSize, 18f * ImGui.getFontSize)) heard.tuning = numbers.draw(heard.tuning)
    ImGui.endChild()
  }
}


private object DriftMenu {
  /** in heights of a letter: where the words of a row begin, after its name */
  private inline val column = 8f
}
