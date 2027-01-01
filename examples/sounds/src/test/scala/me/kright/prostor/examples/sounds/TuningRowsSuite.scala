package me.kright.prostor.examples.sounds

import imgui.ImGui
import me.kright.prostor.engine.Gamepad
import me.kright.prostor.engine.panel.MenuPad
import me.kright.prostor.voices.{EngineSound, TyreSound}
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

class TuningRowsSuite extends AnyFunSuite {
  test("all numbers go out as text and come in by it, one is dragged, and what cannot be changes nothing") {
    val pad = new Gamepad
    val navigation = new MenuPad(pad)
    val rows = new TuningRows
    var tyre = TyreSound()
    ImGui.createContext()
    try {
      ImGui.getIO.setIniFilename(null)
      ImGui.getIO.setDisplaySize(1280, 800)
      ImGui.getIO.getFonts.build()
      var isOpen = false

      def frame(buttons: Int): Unit = {
        ImGui.getIO.setDeltaTime(1f / 60)
        ImGui.newFrame()
        pad.hold(buttons)
        isOpen = navigation.turn(isOpen)
        if (isOpen) {
          ImGui.begin("tuning")
          tyre = rows.draw(tyre)
          ImGui.pushID("engine")
          assert(rows.draw(EngineSound.eight) == EngineSound.eight)
          ImGui.popID()
          ImGui.end()
        }
        ImGui.render()
      }
      def press(buttons: Int*): Unit = for (button <- buttons) {
        for (_ <- 0 until 3) frame(1 << button)
        for (_ <- 0 until 3) frame(0)
      }

      press(GLFW_GAMEPAD_BUTTON_START, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_A)
      assert(tyre == TyreSound() && ImGui.getClipboardText == TyreSound().text)

      ImGui.setClipboardText("squealHertz = 700\nrollDb = 70")
      press(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_A)
      assert(tyre == TyreSound(squealHertz = 700, rollDb = 70))
      for (wrong <- Seq("squealHertz = -3", "no numbers at all")) {
        ImGui.setClipboardText(wrong)
        press(GLFW_GAMEPAD_BUTTON_A)
        assert(tyre == TyreSound(squealHertz = 700, rollDb = 70))
      }

      press(GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_DPAD_DOWN, GLFW_GAMEPAD_BUTTON_A)
      press(Seq.fill(5)(GLFW_GAMEPAD_BUTTON_DPAD_LEFT)*)
      press(GLFW_GAMEPAD_BUTTON_B)
      assert(tyre.squealDb < TyreSound().squealDb && tyre.copy(squealDb = TyreSound().squealDb) == TyreSound(squealHertz = 700, rollDb = 70))
    } finally ImGui.destroyContext()
  }
}
