package me.kright.prostor.examples.drift

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.acoustics.{AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.engine.*
import me.kright.prostor.examples.sounds.{DemoSound, Gamepad}
import me.kright.prostor.examples.town.Town
import me.kright.prostor.sound.SoundWorld
import me.kright.prostor.view.ClearNoon
import me.kright.prostor.voices.EngineSound
import org.lwjgl.glfw.GLFW.*

import scala.util.Using

class DriftMenuSuite extends ExampleTests {
  cardTest("drift: the panel \"tune the car by ear\" opens, gives all numbers of the car as text, takes some back, and another engine is chosen there") { card =>
    Using.Manager { use =>
      val app = use(new ProstorApp("test", 1280, 720, new HeadlessRun(600), inspector = true, environment = ClearNoon(), card = sameAs(card), cache = null))
      val sound = new DemoSound(new SoundWorld, use(new AcousticWorld(AcousticQuality.Light, Ears.Speakers)))
      val heard = new CarSound(sound.world, new Gearbox, Town.ground.surface)
      val pad = new Gamepad
      val menu = new DriftMenu(app, sound, heard, pad)

      def frame(buttons: Int): Unit = {
        assert(app.nextFrame())
        pad.hold(buttons, Map.empty)
        menu.draw()
        app.draw(app.look(Pga3dMotor.id))
      }
      def press(buttons: Int*): Unit = for (button <- buttons) {
        for (_ <- 0 until 3) frame(1 << button)
        for (_ <- 0 until 3) frame(0)
      }
      val (down, right, choose) = (GLFW_GAMEPAD_BUTTON_DPAD_DOWN, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_A)

      press(GLFW_GAMEPAD_BUTTON_START, down, down, down, down, choose)
      press(down, right, right, choose)
      assert(heard.tuning == CarTuning(engine = EngineSound.eight))

      // into the numbers, and to the first button there
      press(down, choose, choose)
      val text = ImGui.getClipboardText
      assert(text == heard.tuning.text)
      for (part <- Seq("engine.exhaust.pipes.7", "engine.body.levelDb", "tyre.squealHertz", "gears.gears.5.driven", "pipe.highDb", "wind.from")) assert(text.contains(s"$part = "), part)

      ImGui.setClipboardText("gears.levelDb = 90\npipe.highDb = -20")
      press(right, choose)
      assert(heard.tuning.gears.levelDb == 90 && heard.tuning.pipe.highDb == -20 && heard.tuning.engine == EngineSound.eight)
    }.get
  }
}
