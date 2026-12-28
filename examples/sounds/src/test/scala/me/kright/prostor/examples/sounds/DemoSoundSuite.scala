package me.kright.prostor.examples.sounds

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.acoustics.*
import me.kright.prostor.model.SolidMesh
import me.kright.prostor.sound.{SoundClip, SoundRecording, SoundWorld}
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Without a card and a window: ImGui makes its lists of triangles, and nobody draws them. */
class DemoSoundSuite extends AnyFunSuite {
  private def withSound[T](file: Path | Null)(body: DemoSound => T): T =
    Using.resource(new AcousticWorld(AcousticQuality.Light, Ears.Speakers))(acoustics => body(new DemoSound(new SoundWorld, acoustics, file)))

  private def withFile(body: Path => Unit): Unit = {
    val folder = Files.createTempDirectory("prostor-sound").nn
    val file = folder.resolve("kept").resolve("sound.txt").nn
    try body(file) finally {
      Files.deleteIfExists(file)
      Files.deleteIfExists(file.getParent)
      Files.delete(folder)
    }
  }

  test("what a player has told is there at the next start; the first one has loudspeakers and writes no file") {
    withFile { file =>
      withSound(file) { sound =>
        assert(sound.ears == Ears.Speakers)
        sound.keep()
        assert(!Files.exists(file))
        sound.ears = Ears.Headphones
        sound.world.settings = sound.world.settings.withVolume("engine", 0.4)
        sound.keep()
      }
      withSound(file) { sound =>
        assert(sound.ears == Ears.Headphones && sound.world.settings.volume("engine") == 0.4 && sound.refusal == null)
      }
    }
  }

  test("walls are heard unless a player says no, and that is kept; where there are none nobody is asked") {
    withFile { file =>
      val walls = Using.resource(Arena.ofShared())(arena => new AcousticMesh("house", ArraySeq(AcousticPart(SolidMesh.box("house", -9, -9, 5, 9, 9, 6)(using arena), AcousticMaterial.brick))))
      def isHidden(surrounded: Boolean = true, told: Option[Boolean] = None): Boolean = withSound(file) { sound =>
        if (surrounded) sound.surround(walls)
        assert(sound.hasWalls == surrounded)
        told.foreach(sound.hearsWalls = _)
        sound.keep()
        val bell = sound.world.play(SoundClip.of(1)(t => Math.sin(3000 * t)), Pga3dPoint(0, 0, 12), levelDb = 80, isLooped = true)
        var words = ""
        SoundRecording.of(sound.world, frames = 10, dt = 1.0 / 60) { (_, dt) =>
          sound.world.next(dt, Pga3dMotor.id)
          words = sound.world.explain(bell)
        }
        words.contains("behind `house`")
      }
      assert(!isHidden(surrounded = false) && isHidden() && !Files.exists(file))
      assert(!isHidden(told = Some(false)) && !isHidden())
      assert(isHidden(told = Some(true)) && isHidden())
    }
  }

  test("a file that is not understood is told of, and the usual settings hold") {
    withFile { file =>
      Files.createDirectories(file.getParent)
      Files.writeString(file, "heard = many")
      withSound(file)(sound => assert(sound.refusal.nn.contains("sound.txt") && sound.ears == Ears.Speakers))
    }
  }

  test("a button of a gamepad was pressed in the frame it goes down, and is down as long as it is held") {
    val pad = new Gamepad
    val start = 1 << GLFW_GAMEPAD_BUTTON_START
    val seen = for (buttons <- Seq(0, start, start, 0)) yield {
      pad.hold(buttons)
      (pad.wasPressed(GLFW_GAMEPAD_BUTTON_START), pad.isDown(GLFW_GAMEPAD_BUTTON_START))
    }
    assert(seen == Seq((false, false), (true, true), (false, true), (false, false)))
    assert(pad.axis(GLFW_GAMEPAD_AXIS_LEFT_X) == 0, "there is none")
  }

  test("by a gamepad alone: Start opens the menu, the cross goes to the headphones and to a volume, A takes them, and Start closes it") {
    withFile { file =>
      withSound(file) { sound =>
        val rows = new SoundRows(sound, ArraySeq("master", "engine"))
        val pad = new Gamepad
        val navigation = new MenuPad(pad)
        var isOpen = false
        ImGui.createContext()
        try {
          ImGui.getIO.setIniFilename(null)
          ImGui.getIO.setDisplaySize(1280, 800)
          ImGui.getIO.getFonts.build()

          def frame(buttons: Int): Unit = {
            ImGui.getIO.setDeltaTime(1f / 60)
            ImGui.newFrame()
            pad.hold(buttons)
            isOpen = navigation.turn(isOpen)
            if (isOpen) {
              ImGui.begin("menu")
              rows.draw(column = 8f)
              ImGui.end()
            }
            ImGui.render()
          }
          def press(button: Int): Unit = {
            for (_ <- 0 until 3) frame(1 << button)
            for (_ <- 0 until 3) frame(0)
          }

          press(GLFW_GAMEPAD_BUTTON_A)
          assert(!isOpen && sound.ears == Ears.Speakers)
          press(GLFW_GAMEPAD_BUTTON_START)
          assert(isOpen)
          press(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT)
          press(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT)
          press(GLFW_GAMEPAD_BUTTON_A)
          assert(sound.ears == Ears.Headphones)
          press(GLFW_GAMEPAD_BUTTON_DPAD_DOWN)
          press(GLFW_GAMEPAD_BUTTON_A)
          for (_ <- 0 until 5) press(GLFW_GAMEPAD_BUTTON_DPAD_LEFT)
          press(GLFW_GAMEPAD_BUTTON_B)
          val volumes = Seq("master", "engine").map(sound.world.settings.volume)
          assert(volumes.min < 0.97 && volumes.max == 1, s"$volumes")
          press(GLFW_GAMEPAD_BUTTON_START)
          assert(!isOpen)
          assert(Files.readString(file).contains("ears = Headphones"))
        } finally ImGui.destroyContext()
      }
    }
  }
}
