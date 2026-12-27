package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.scenefile.{Layout, LayoutShape, LayoutThing}
import me.kright.prostor.model.{Placement, SolidShape}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}

/** a scene that is blocked out by shapes */
class ShapesDeskSuite extends EditorTests {
  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  private def activeOf(hand: EditorHand): LayoutThing = deskOf(hand).scene.layout.thing(deskOf(hand).chosen.active.nn)

  private def sizeOf(hand: EditorHand): Pga3dVector = activeOf(hand).shape.nn.size

  private def isNear(a: Pga3dVector, b: Pga3dVector): Boolean = (a - b).norm < 1e-9

  private def keys(hand: EditorHand, keys: Int*): Unit = keys.foreach(hand.press(_))

  /** seen from the front and above */
  private def look(hand: EditorHand): Unit = hand.look(from = Pga3dPoint(-5, 7, 14), to = Pga3dPoint(0, 0.5, 0))

  private def add(hand: EditorHand, shape: String, at: Pga3dPoint): Unit = {
    hand.press(KeyChord.shift(GLFW_KEY_A))
    hand.choose(shape)
    hand.aim(at)
    hand.holding(GLFW_KEY_LEFT_CONTROL) {
      hand.turn(3)
      hand.click()
    }
  }

  test("sides come to whole metres, whatever the length: 1 m and 2 m side by side have no gap") {
    for (length <- Seq(1.0, 2.0, 0.3, 2.5, 12.0); middle <- Seq(0.0, 0.49, 3.7, -2.2)) {
      val side = HangingThing.onMetres(middle, length) - length / 2
      assert(Math.abs(side - Math.rint(side)) < 1e-12 && Math.abs(HangingThing.onMetres(middle, length) - middle) <= 0.5 + 1e-12)
    }
  }

  cardTest("Shift+A has the shapes first, by the words of Blender too; Ctrl puts the sides on whole metres, S with an axis makes a wall of a box, and a copy is stretched for itself") { card =>
    val file = newFolder().resolve("street.jsonl")
    editing(card, file) { hand =>
      hand.turn(3)
      look(hand)
      val desk = deskOf(hand)
      hand.press(KeyChord.shift(GLFW_KEY_A))
      assert(hand.editor.menu.offered.map(_.name).take(6) == SolidShape.values.toSeq.map(_.toString.toLowerCase).patch(1, Seq("plane"), 0))
      for ((typed, name) <- Seq("cube" -> "box", "wedge" -> "ramp", "sphere" -> "ball", "floor" -> "plane", "empty" -> "a place without a model")) {
        hand.write(typed)
        assert(hand.editor.menu.offered.head.name == name)
        for (_ <- typed) hand.press(GLFW_KEY_BACKSPACE)
      }
      hand.press(GLFW_KEY_ESCAPE)

      add(hand, "cube", at = Pga3dPoint(-2.3, 0, 1.2))
      val box = activeOf(hand)
      assert(box.line == s"""{"thing":"${box.name}","box":[1,1,1],"grid":true,"at":[-2.5,0,1.5]}""" && box.name.startsWith("box-"))
      keys(hand, GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_1, GLFW_KEY_2, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_Y, GLFW_KEY_2, GLFW_KEY_PERIOD, GLFW_KEY_4, GLFW_KEY_ENTER)
      assert(sizeOf(hand) == Pga3dVector(12, 2.4, 1) && activeOf(hand).at == box.at)

      hand.press(KeyChord.shift(GLFW_KEY_D))
      keys(hand, GLFW_KEY_Z, GLFW_KEY_MINUS, GLFW_KEY_3, GLFW_KEY_ENTER, GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_PERIOD, GLFW_KEY_5, GLFW_KEY_ENTER)
      assert(sizeOf(hand) == Pga3dVector(6, 2.4, 1) && desk.scene.layout.thing(box.name).shape.nn.size.x == 12)
      assert(desk.scene.layout.models.isEmpty)

      val built = desk.scene.layout
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(Layout.read(file).text == built.text)
      for (_ <- 0 until 4) hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(desk.scene.layout.things.size == 2 && desk.scene.layout.thing(box.name) == box)
    }
  }

  cardTest("a ball on a side pulls it to whole metres and the other side stays; Esc gives back what stands, and a stretch that goes on is seen by a click's sight too") { card =>
    val file = newFolder().resolve("street.jsonl")
    val wall = LayoutThing("wall", LayoutShape(SolidShape.Box, Pga3dVector(6.4, 2, 1)), Placement.at(0.2, 0, 0))
    Layout.empty(file.getParent.nn).withThing(wall).write(file)
    editing(card, file) { hand =>
      hand.turn(3)
      look(hand)
      val desk = deskOf(hand)
      desk.panel.isOpen = false
      hand.click(Pga3dPoint(0.2, 1, 0.5))
      assert(desk.chosen.names == Seq("wall"))
      hand.aim(Pga3dPoint(3.4, 1, 0))
      hand.turn(2)
      hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.aim(Pga3dPoint(4.8, 1, 0))
        hand.holding(GLFW_KEY_LEFT_CONTROL) {
          hand.turn(2)
          assert(hand.editor.desk.doing.startsWith("Size: 8.000 m along x"), hand.editor.desk.doing)
          val shown = desk.scene.standing.layout.thing("wall")
          assert(shown.shape.nn.size == Pga3dVector(8, 2, 1) && desk.scene.layout.thing("wall") == wall)
          hand.turn()
          val edge = hand.app.onDisplay(hand.editor.camera.viewpoint, Pga3dPoint(4.7, 1, 0.5)).nn
          assert(hand.app.pick(edge.x * hand.app.width, edge.y * hand.app.height).exists(_.node.root.name == "wall"))
        }
        hand.press(GLFW_KEY_ESCAPE)
      }
      assert(desk.scene.layout.thing("wall") == wall && (desk.scene.standing.layout eq desk.scene.layout) && !desk.hasChanges)

      hand.aim(Pga3dPoint(3.4, 1, 0))
      hand.turn(2)
      hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.aim(Pga3dPoint(4.8, 1, 0))
        hand.holding(GLFW_KEY_LEFT_CONTROL)(hand.turn(2))
        hand.holding(GLFW_KEY_LEFT_CONTROL) {
          hand.turn()
        }
      }
      val pulled = activeOf(hand)
      assert(Math.abs(pulled.at.x - pulled.shape.nn.size.x / 2 + 3) < 1e-3 && pulled.shape.nn.size.x > 7.5, pulled.line)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(desk.scene.layout.thing("wall") == wall)
    }
  }

  cardTest("from the top without perspective Ctrl puts the sides on whole metres, S with an axis stretches, and a ball pulls a side") { card =>
    editing(card, newFolder().resolve("street.jsonl")) { hand =>
      hand.turn(3)
      deskOf(hand).panel.isOpen = false
      look(hand)
      hand.press(GLFW_KEY_KP_7)
      hand.turn(20)
      assert(hand.editor.axes.name == "Top Orthographic")
      add(hand, "cube", at = Pga3dPoint(-2.3, 0, 1.2))
      assert(activeOf(hand).at == Placement.at(-2.5, 0, 1.5).pose.origin && sizeOf(hand) == Pga3dVector(1, 1, 1), activeOf(hand).line)
      keys(hand, GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_6, GLFW_KEY_ENTER)
      hand.aim(Pga3dPoint(0.5, 0.5, 1.5))
      hand.turn(2)
      hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.aim(Pga3dPoint(2.6, 0.5, 1.5))
        hand.holding(GLFW_KEY_LEFT_CONTROL)(hand.turn(2))
        assert(hand.editor.desk.doing.startsWith("Size: 8.000 m along x"), hand.editor.desk.doing)
        hand.press(GLFW_KEY_ESCAPE)
      }
      assert(sizeOf(hand) == Pga3dVector(6, 1, 1))
    }
  }

  cardTest("a shape and a car together: S with an axis stretches the one, and both go apart; S alone makes both larger") { card =>
    val folder = newFolder()
    Files.copy(carFile(), folder.resolve("car.gltf"))
    val file = folder.resolve("street.jsonl")
    Files.writeString(file, """{"layout":1}
      |{"model":"car","file":"car.gltf"}
      |{"thing":"car","model":"car","at":[-2,0,0]}
      |{"thing":"wall","ball":[1,2,3],"at":[2,0,0]}
      |""".stripMargin)
    editing(card, file) { hand =>
      hand.turn(3)
      look(hand)
      val desk = deskOf(hand)
      hand.press(GLFW_KEY_A)
      assert(desk.chosen.names.size == 2)
      keys(hand, GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_3, GLFW_KEY_ENTER)
      def car: LayoutThing = desk.scene.layout.thing("car")
      def wall: LayoutThing = desk.scene.layout.thing("wall")
      assert(car.at == Pga3dPoint(-6, 0, 0) && car.scale == 1 && wall.at == Pga3dPoint(6, 0, 0) && isNear(wall.shape.nn.size, Pga3dVector(3, 2, 3)))
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      keys(hand, GLFW_KEY_S, GLFW_KEY_2, GLFW_KEY_ENTER)
      assert(car.at == Pga3dPoint(-4, 0, 0) && car.scale == 2 && isNear(wall.shape.nn.size, Pga3dVector(2, 4, 6)) && wall.scale == 1)
    }
  }

  cardTest("the panel has width, height, depth and the look, for all that is chosen too") { card =>
    val file = newFolder().resolve("street.jsonl")
    val shape = LayoutShape(SolidShape.Box, Pga3dVector(1, 2, 3))
    Layout.empty(file.getParent.nn).withThing(LayoutThing("a", shape, Placement.at(-3, 0, 0))).withThing(LayoutThing("b", shape, Placement.id)).withThing(LayoutThing("place", null, Placement.at(3, 0, 0))).write(file)
    editing(card, file) { hand =>
      hand.turn(3)
      val desk = deskOf(hand)

      def key(key: Int): Unit = for (isDown <- Seq(true, false)) hand.turnWith(ImGui.getIO.addKeyEvent(key, isDown))
      /** @param tabs from the start, then from the last field, which the first of them takes again */
      def typeInto(tabs: Int, text: String): Unit = {
        hand.turnWith(ImGui.setWindowFocus("editor/scene"))
        for (_ <- 0 until tabs) key(ImGuiKey.Tab)
        hand.turnWith(ImGui.getIO.addInputCharactersUTF8(text))
        key(ImGuiKey.Enter)
      }
      def shapeOf(name: String): LayoutShape = desk.scene.layout.thing(name).shape.nn

      desk.chosen.choose(scala.collection.immutable.ArraySeq("place", "a", "b"))
      hand.turn(2)
      typeInto(tabs = 7, "4.5")
      assert(shapeOf("b").size == Pga3dVector(4.5, 2, 3) && shapeOf("a") == shape)
      desk.panel.numbers.isForAll = true
      typeInto(tabs = 2, "0.0001")
      assert(shapeOf("b").size == Pga3dVector(4.5, 0.001, 3) && shapeOf("a").size == Pga3dVector(1, 0.001, 3) && desk.scene.layout.thing("place").isPlace)
      typeInto(tabs = 6, "0.25")
      assert(Seq("a", "b").forall(name => shapeOf(name).look.roughness == 0.25), desk.scene.layout.text)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(shapeOf("a") == shape && shapeOf("b").size == Pga3dVector(4.5, 2, 3))
    }
  }

  cardTest("a flat box of 20 m is ground and locked, a round one is not; a shape is dropped by its lowest point") { card =>
    val file = newFolder().resolve("street.jsonl")
    Files.writeString(file, """{"layout":1}
      |{"thing":"ball","ball":[1,1,1],"at":[0,3,0]}
      |{"thing":"disk","cylinder":[20,0.1,20],"at":[0,-1,0]}
      |{"thing":"floor","box":[20,0.1,20],"at":[0,0,0]}
      |""".stripMargin)
    editing(card, file) { hand =>
      hand.turn(3)
      val desk = deskOf(hand)
      assert(desk.states.isLocked("floor") && !desk.states.isLocked("disk"))
      desk.chosen.choose(scala.collection.immutable.ArraySeq("ball"))
      hand.press(GLFW_KEY_END)
      assert(Math.abs(desk.scene.layout.thing("ball").at.y - 0.1) < 1e-3)
    }
  }
}
