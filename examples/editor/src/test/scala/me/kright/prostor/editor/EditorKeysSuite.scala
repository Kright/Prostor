package me.kright.prostor.editor

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.AppPanel
import me.kright.prostor.engine.camera.{OrbitGrip, OrbitSide}
import me.kright.prostor.scene.SceneView
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Files
import scala.collection.immutable.ArraySeq

/** every row of the table of keys, by the keys that it names */
class EditorKeysSuite extends EditorTests {
  private val ofCommands = Map[String, EditorHand => Unit](
    "Viewport shading" -> { hand =>
      hand.press(GLFW_KEY_Z)
      hand.choose("normals")
      assert(hand.app.view == SceneView.Normals && !hand.editor.menu.isOpen)
      hand.press(GLFW_KEY_Z)
      hand.choose("lit")
      assert(hand.app.view == null)
      hand.press(GLFW_KEY_Z)
      hand.choose("raylight")
      assert(hand.app.view == null && hand.editor.status.text.startsWith("RayLight: not here"))
    },
    "Overlays: the grid and the marks" -> { hand =>
      hand.press(KeyChord(GLFW_KEY_Z, isShift = true, isAlt = true))
      assert(!hand.app.floorGrid.isShown && !hand.editor.menu.isOpen)
      assert(hand.app.floorGrid.height == deskOf(hand).box.nn.min.y)
      hand.press(KeyChord(GLFW_KEY_F3))
      hand.choose("grid")
      assert(hand.app.floorGrid.isShown)
    },
    "An hour later" -> { hand =>
      hand.press(GLFW_KEY_RIGHT_BRACKET)
      assert(deskOf(hand).light.hour == 11 && hand.editor.status.text.contains("11:00"))
      for (_ <- 0 until 12) hand.press(GLFW_KEY_RIGHT_BRACKET)
      assert(deskOf(hand).light.hour == 18)
    },
    "An hour earlier" -> { hand =>
      val before = hand.picture
      hand.press(GLFW_KEY_LEFT_BRACKET)
      assert(deskOf(hand).light.hour == 9 && hand.picture != before)
    },
    "The panel of the model" -> { hand =>
      hand.press(GLFW_KEY_N)
      assert(!deskOf(hand).panel.isOpen)
      hand.press(GLFW_KEY_N)
      assert(deskOf(hand).panel.isOpen)
    },
    "Look for a command" -> { hand =>
      hand.press(GLFW_KEY_F3)
      assert(hand.editor.menu.isOpen && hand.editor.menu.offered.map(_.name) == hand.editor.keys.commands.map(_.name))
      hand.choose("panel")
      assert(!deskOf(hand).panel.isOpen)
    },
    "New" -> { hand =>
      hand.press(KeyChord.ctrl(GLFW_KEY_N))
      assert(hand.editor.desk.isInstanceOf[SceneDesk] && hand.editor.desk.file == null)
    },
    "Open…" -> { hand =>
      hand.press(KeyChord.ctrl(GLFW_KEY_O))
      assert(hand.editor.files.isOpen)
    },
    "Open recent" -> { hand =>
      val chord = KeyChord(GLFW_KEY_O, isCtrl = true, isShift = true)
      val model = hand.editor.desk.file.nn
      val scene = Files.writeString(newFolder().resolve("yard.jsonl"), "{\"layout\":1}\n")
      hand.dropped = ArraySeq(scene.toString)
      hand.turn(2)
      hand.press(KeyChord.ctrl(GLFW_KEY_N))
      hand.press(chord)
      hand.choose("yard")
      hand.turn()
      assert(scene.toAbsolutePath.equals(hand.editor.desk.file))
      hand.press(chord)
      hand.choose("model")
      hand.turn()
      assert(model.equals(hand.editor.desk.file))
    },
    "Quit" -> { hand =>
      hand.press(KeyChord.ctrl(GLFW_KEY_Q))
      assert(hand.editor.isOver)
    },
    "All keys" -> { hand =>
      hand.press(GLFW_KEY_F3)
      hand.choose("all keys")
      assert(hand.editor.help.isOpen)
    },
    "To what is chosen" -> (hand => returns(hand, GLFW_KEY_KP_DECIMAL, "to what is chosen")),
    "To all" -> (hand => returns(hand, GLFW_KEY_HOME, "to all")),
    "Without perspective" -> { hand =>
      val before = hand.editor.camera.orbit.view
      hand.press(GLFW_KEY_KP_5)
      assert(hand.editor.axes.name == "User Orthographic" && hand.editor.camera.orbit.view == before && hand.editor.camera.viewpoint.groups(0).cameras(0).begins > 1e5)
      search(hand, "without perspective")
      assert(hand.editor.axes.name == "User Perspective" && hand.editor.camera.viewpoint.groups(0).cameras(0).begins == 0)
    },
    "Fly" -> { hand =>
      for (begin <- Seq[() => Unit](() => hand.press(KeyChord.shift(GLFW_KEY_GRAVE_ACCENT)), () => search(hand, "fly"))) {
        begin()
        val before = eye(hand)
        hand.holding(GLFW_KEY_W)(hand.turn(3))
        hand.press(GLFW_KEY_N)
        assert(eye(hand) != before && hand.editor.camera.orbit.isFlying && deskOf(hand).panel.isOpen, "keys are of the flight")
        assert(hand.editor.status.text.contains("a click stays here"))
        hand.click()
        assert(!hand.editor.camera.orbit.isFlying)
      }
    },
    "From the front" -> (hand => looksFrom(hand, KeyChord(GLFW_KEY_KP_1), "from the front", Pga3dVector(0, 0, -1))),
    "From the back" -> (hand => looksFrom(hand, KeyChord.ctrl(GLFW_KEY_KP_1), "from the back", Pga3dVector(0, 0, 1))),
    "From the right" -> (hand => looksFrom(hand, KeyChord(GLFW_KEY_KP_3), "from the right", Pga3dVector(-1, 0, 0))),
    "From the left" -> (hand => looksFrom(hand, KeyChord.ctrl(GLFW_KEY_KP_3), "from the left", Pga3dVector(1, 0, 0))),
    "From the top" -> (hand => looksFrom(hand, KeyChord(GLFW_KEY_KP_7), "from the top", Pga3dVector(0, -1, 0))),
    "From below" -> (hand => looksFrom(hand, KeyChord.ctrl(GLFW_KEY_KP_7), "from below", Pga3dVector(0, 1, 0))),
    "Laptop: no middle button, no numpad" -> { hand =>
      search(hand, "laptop")
      hand.press(GLFW_KEY_7)
      hand.turn(20)
      assert(hand.editor.axes.name == "Top Orthographic" && hand.editor.camera.orbit.emulatesMiddleButton)
      search(hand, "laptop")
      hand.press(GLFW_KEY_1)
      hand.turn(20)
      assert(hand.editor.axes.name == "Top Orthographic")
    },
    "Remote, a door for an agent" -> { hand =>
      search(hand, "remote")
      assert(hand.editor.door.isOpen)
      search(hand, "remote")
      assert(!hand.editor.door.isOpen)
    },
    "Times, memory, settings" -> { hand =>
      hand.press(GLFW_KEY_F1)
      assert(hand.app.inspecting.nn.shows(AppPanel.Times))
      search(hand, "times")
      assert(!hand.app.inspecting.nn.showsPanels)
    },
    "Frame graph" -> { hand =>
      hand.press(GLFW_KEY_F4)
      assert(hand.app.inspecting.nn.showsGraph)
      search(hand, "graph")
      assert(!hand.app.inspecting.nn.showsGraph)
    },
    // they want a window, and the second writes a file: tests of the engine have them
    "Full screen" -> (_ => ()),
    "Save a picture" -> (_ => ()))

  /** those of `OrbitCamera` have their tests in the engine: here is only that it is told of all that it needs */
  private val ofEngine = Map[String, EditorHand => Unit](
    "middle button" -> { hand =>
      val before = eye(hand)
      hand.dragging(GLFW_MOUSE_BUTTON_MIDDLE) {
        hand.turn()
        hand.x += 50
        hand.turn()
      }
      assert(eye(hand) != before)
    },
    "Shift+middle button" -> { hand =>
      val before = eye(hand)
      hand.holding(GLFW_KEY_LEFT_SHIFT)(hand.dragging(GLFW_MOUSE_BUTTON_MIDDLE) {
        hand.turn()
        hand.x += 50
        hand.turn()
      })
      assert(eye(hand)._1 != before._1 && (eye(hand)._2 - before._2).norm < 1e-9)
    },
    "wheel, Ctrl+middle button" -> { hand =>
      val before = hand.editor.camera.orbit.view.distance
      hand.roll(2)
      assert(hand.editor.camera.orbit.view.distance < before)
    },
    "numpad 9" -> { hand =>
      val before = eye(hand)
      hand.press(GLFW_KEY_KP_9)
      hand.turn(20)
      assert(eye(hand)._2.z * before._2.z < 0)
    },
    "numpad 2, 4, 6, 8" -> { hand =>
      val before = eye(hand)
      hand.press(GLFW_KEY_KP_4)
      hand.turn(20)
      assert(eye(hand) != before)
    },
    "numpad +, -" -> { hand =>
      val before = hand.editor.camera.orbit.view.distance
      hand.press(GLFW_KEY_KP_ADD)
      hand.turn(20)
      assert(hand.editor.camera.orbit.view.distance < before)
    },
    "the axes at the top right" -> { hand =>
      def ball(side: OrbitSide): Unit = {
        val found = hand.editor.axes.placeOf(OrbitGrip.at(side))
        hand.x = found.x
        hand.y = found.y
        hand.click()
        hand.turn(20)
      }

      ball(OrbitSide.Top)
      assert(eye(hand)._2.y < -0.999)
      ball(OrbitSide.Top)
      assert(eye(hand)._2.y > 0.999)
    },
    "a scene let go over the window" -> { hand =>
      hand.dropped = ArraySeq(Files.writeString(newFolder().resolve("yard.jsonl"), "{\"layout\":1}\n").toString)
      hand.turn(2)
      assert(hand.editor.desk.name == "yard.jsonl")
    },
    "a file let go over the window" -> { hand =>
      val other = carFile()
      hand.dropped = ArraySeq(other.toString)
      hand.turn()
      assert(deskOf(hand).looked.file.equals(other.toAbsolutePath))
    },
    "Shift+right button" -> { hand =>
      hand.holding(GLFW_KEY_LEFT_SHIFT)(hand.dragging(GLFW_MOUSE_BUTTON_RIGHT) {
        hand.x += 100
        hand.turn()
      })
      assert(deskOf(hand).light.hour == 11)
    })

  private def deskOf(hand: EditorHand): ModelDesk = hand.editor.desk.asInstanceOf[ModelDesk]

  /** as a line of the search does it */
  private def search(hand: EditorHand, name: String): Unit = {
    hand.press(GLFW_KEY_F3)
    hand.choose(name)
  }

  /** to the same from anywhere */
  private def returns(hand: EditorHand, key: Int, name: String): Unit = {
    hand.press(key)
    hand.turn(20)
    val before = hand.editor.camera.orbit.view
    for (go <- Seq[() => Unit](() => hand.press(key), () => search(hand, name))) {
      hand.editor.camera.orbit.view = before.copy(target = Pga3dPoint(5, 0, 0), distance = 50)
      go()
      hand.turn(20)
      val after = hand.editor.camera.orbit.view
      assert((after.target - before.target).norm < 1e-9 && Math.abs(after.distance - before.distance) < 1e-9)
    }
  }

  private def looksFrom(hand: EditorHand, chord: KeyChord, name: String, forward: Pga3dVector): Unit = {
    for (go <- Seq[() => Unit](() => hand.press(chord), () => search(hand, name))) {
      hand.look(from = Pga3dPoint(3, 4, 5), to = Pga3dPoint(0, 0, 0))
      go()
      hand.turn(20)
      assert((eye(hand)._2 - forward).norm < 1e-3)
    }
  }

  private def eye(hand: EditorHand) = {
    val camera = hand.editor.camera.viewpoint.groups(0).cameras(0)
    (camera.eye, camera.axisForward)
  }

  cardTest("each command and each key of the engine has a test here") { card =>
    editing(card)(hand => assert(hand.editor.keys.commands.map(_.name).toSet == ofCommands.keySet && hand.editor.keys.rows.collect { case row: EngineKeys => row.keys }.toSet == ofEngine.keySet))
  }

  for ((name, check) <- ofCommands.toSeq.sortBy(_._1)) cardTest(s"$name: the command does what its row says, by its key and out of the search")(alone(check))

  for ((keys, check) <- ofEngine.toSeq.sortBy(_._1)) cardTest(s"$keys: read by the engine")(alone(check))

  /** each with an editor that nobody has touched */
  private def alone(check: EditorHand => Unit)(card: VulkanPhysicalDevice): Unit = editing(card) { hand =>
    hand.turn(3)
    check(hand)
  }

  cardTest("a key of Blender for what is not here says so, and changes nothing") { card =>
    editing(card) { hand =>
      hand.turn(3)
      val before = eye(hand)
      for ((key, word) <- Seq(KeyChord(GLFW_KEY_TAB) -> "Blender", KeyChord(GLFW_KEY_KP_0) -> "cameras", KeyChord.ctrl(GLFW_KEY_P) -> "parents")) {
        hand.press(key)
        assert(hand.editor.status.text.startsWith(s"$key: ") && hand.editor.status.text.contains(word))
      }
      assert(eye(hand) == before)
      hand.turn(400)
      assert(hand.editor.status.text.startsWith("The menus"))
    }
  }

  cardTest("a menu has all keys while it is open; the arrows go through what is left, Backspace gives letters back, Esc and the right button take nothing") { card =>
    editing(card) { hand =>
      hand.turn(3)
      val (before, menu) = (eye(hand), hand.editor.menu)
      hand.press(GLFW_KEY_Z)
      hand.write("n")
      hand.press(GLFW_KEY_N)
      hand.holding(GLFW_KEY_KP_4)(hand.turn(3))
      assert(deskOf(hand).panel.isOpen && eye(hand) == before && menu.offered.size < 11)
      hand.press(GLFW_KEY_BACKSPACE)
      assert(menu.offered.size == 11)
      hand.press(GLFW_KEY_DOWN)
      hand.press(GLFW_KEY_DOWN)
      hand.press(GLFW_KEY_UP)
      hand.press(GLFW_KEY_ENTER)
      assert(hand.app.view == SceneView.Overdraw)

      for (leave <- Seq[() => Unit](() => hand.press(GLFW_KEY_ESCAPE), () => hand.click(GLFW_MOUSE_BUTTON_RIGHT))) {
        hand.press(GLFW_KEY_Z)
        hand.write("nothing of that name")
        hand.press(GLFW_KEY_ENTER)
        assert(menu.isOpen && menu.offered.isEmpty)
        leave()
        assert(!menu.isOpen && hand.app.view == SceneView.Overdraw)
      }
    }
  }
}
