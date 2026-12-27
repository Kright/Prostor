package me.kright.prostor.editor

import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.scenefile.{Layout, LayoutLamp, LayoutShape, LayoutThing}
import me.kright.prostor.model.{Placement, SolidShape}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** every row of the table of keys of a scene, by the keys that it names */
class SceneKeysSuite extends EditorTests {
  private val text =
    """{"layout":1}
      |{"sky":{"latitude":0.8,"day":172,"hour":10}}
      |{"model":"block","file":"block.gltf"}
      |{"thing":"back","model":"block","at":[0,0,-1],"own":{"kind": "door"}}
      |{"thing":"front","model":"block","at":[0,0,3],"yaw":0.5,"scale":1.2}
      |{"thing":"side","model":"block","at":[3,0,0]}
      |{"thing":"slab","box":[40,0.2,40],"material":{"color":[0.4,0.4,0.4],"roughness":0.9},"at":[0,-0.2,0]}
      |{"thing":"start","at":[-3,0,0]}
      |""".stripMargin
  /** on the front block and before the back one, beside the arrows */
  private val onFront = Pga3dPoint(0.3, 0.7, 3.5)
  private val onSide = Pga3dPoint(3, 0.7, 0.5)

  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  private def layoutOf(hand: EditorHand): Layout = deskOf(hand).scene.layout

  private def chosenOf(hand: EditorHand): Set[String] = deskOf(hand).chosen.names.toSet

  private def thing(hand: EditorHand, name: String): LayoutThing = layoutOf(hand).thing(name)

  private def file(): Path = {
    val folder = newFolder()
    TestBoxFile.write(folder.resolve("block.gltf"), Pga3dVector(1, 1, 1))
    Files.writeString(folder.resolve("yard.jsonl"), text)
  }

  private def begin(hand: EditorHand): Unit = {
    val desk = deskOf(hand)
    while (desk.scene.undo() != null) {}
    desk.states.showAll()
    desk.states.unlockAll()
    desk.states.lockGround()
    desk.chosen.choose(ArraySeq.empty)
    desk.panel.isOpen = false
    hand.x = 5
    hand.y = 5
    hand.look(from = Pga3dPoint(0, 1.2, 12), to = Pga3dPoint(0, 0.5, 0))
  }

  private val checks = Map[String, EditorHand => Unit](
    "click, with Shift" -> { hand =>
      hand.click(onFront)
      assert(chosenOf(hand) == Set("front"))
      hand.click()
      assert(chosenOf(hand) == Set("back"))
      hand.click()
      assert(chosenOf(hand) == Set("front"))
      hand.holding(GLFW_KEY_LEFT_SHIFT)(hand.click(onSide))
      assert(deskOf(hand).chosen.names == Seq("front", "side"))
      hand.holding(GLFW_KEY_LEFT_SHIFT)(hand.click(onSide))
      assert(chosenOf(hand) == Set("front"))
      hand.click(Pga3dPoint(-3, 0, 0))
      assert(chosenOf(hand) == Set("start"), "a place without a model")
      hand.click(Pga3dPoint(-1.6, 0, 5))
      assert(chosenOf(hand).isEmpty, "the ground is locked")
    },
    "a drag, with Shift, Ctrl" -> { hand =>
      drag(hand, Pga3dPoint(-1.5, 2, 3), Pga3dPoint(1.5, 0.01, 3))
      assert(chosenOf(hand) == Set("front", "back"))
      hand.holding(GLFW_KEY_LEFT_SHIFT)(drag(hand, Pga3dPoint(2, 2, 0), Pga3dPoint(4, 0.01, 0)))
      assert(chosenOf(hand) == Set("front", "back", "side"))
      hand.holding(GLFW_KEY_LEFT_CONTROL)(drag(hand, Pga3dPoint(4, 0.01, 0), Pga3dPoint(2, 2, 0)))
      assert(chosenOf(hand) == Set("front", "back"))
      drag(hand, Pga3dPoint(3.4, 0.8, 0.5), Pga3dPoint(4, 2, 0.5))
      assert(chosenOf(hand) == Set("side"), "by a corner")
      hand.press(KeyChord.alt(GLFW_KEY_A))
      drag(hand, Pga3dPoint(3.7, 0.8, 0.5), Pga3dPoint(4.5, 2, 0.5))
      assert(chosenOf(hand).isEmpty)
    },
    "By a rectangle" -> { hand =>
      hand.click(onFront)
      hand.press(GLFW_KEY_B)
      assert(hand.editor.status.text.startsWith("a rectangle"))
      drag(hand, Pga3dPoint(1, 0, 3), Pga3dPoint(4, 2, 0))
      assert(chosenOf(hand) == Set("side") && (layoutOf(hand) eq deskOf(hand).scene.standing.layout) && !deskOf(hand).hasChanges, "from the handles, which do not move")
      hand.press(GLFW_KEY_B)
      hand.press(GLFW_KEY_ESCAPE)
      assert(!deskOf(hand).isBusy)
    },
    "All" -> { hand =>
      hand.press(GLFW_KEY_A)
      assert(chosenOf(hand) == Set("back", "front", "side", "start"))
    },
    "None" -> { hand =>
      hand.press(GLFW_KEY_A)
      hand.press(KeyChord.alt(GLFW_KEY_A))
      assert(chosenOf(hand).isEmpty)
    },
    "files let go over the window" -> { hand =>
      hand.aim(Pga3dPoint(-2, 0, 4))
      hand.dropped = ArraySeq(carFile().toString)
      hand.turn(30)
      assert(deskOf(hand).chosen.active.nn.startsWith("car-"))
    },
    "Add, by a part of its name…" -> { hand =>
      hand.press(KeyChord.shift(GLFW_KEY_A))
      hand.choose("car.gltf")
      hand.aim(Pga3dPoint(-2, 0, 4))
      hand.turn(30)
      assert(!deskOf(hand).hasChanges)
      hand.click()
      val added = layoutOf(hand).thing(deskOf(hand).chosen.active.nn)
      assert(added.model.nn == "car" && added.name.startsWith("car-") && (added.at - Pga3dPoint(-2, 0, 4)).norm < 0.05, added.at)
      hand.press(KeyChord.shift(GLFW_KEY_A))
      hand.choose("block")
      hand.aim(Pga3dPoint(3, 1, 0))
      hand.click()
      val onTop = layoutOf(hand).thing(deskOf(hand).chosen.active.nn)
      assert(onTop.model.nn == "block" && Math.abs(onTop.at.y - 1) < 0.01, s"on the block that is there: ${onTop.at}")
      hand.press(KeyChord.shift(GLFW_KEY_A))
      hand.choose("without a model")
      hand.aim(Pga3dPoint(5, 0, 4.2))
      hand.holding(GLFW_KEY_LEFT_CONTROL)(hand.click())
      assert(thing(hand, deskOf(hand).chosen.active.nn).at == Pga3dPoint(5, 0, 4))
      val before = layoutOf(hand)
      hand.press(KeyChord.shift(GLFW_KEY_A))
      hand.choose("block")
      hand.press(GLFW_KEY_ESCAPE)
      assert((layoutOf(hand) eq before) && (deskOf(hand).scene.standing.layout eq before))
    },
    "Move" -> { hand =>
      hand.click(onSide)
      pressAll(hand, GLFW_KEY_G, GLFW_KEY_Y, GLFW_KEY_2, GLFW_KEY_ENTER)
      assert(thing(hand, "side").at == Pga3dPoint(3, 2, 0))
    },
    "Rotate" -> { hand =>
      hand.click(onSide)
      pressAll(hand, GLFW_KEY_R, GLFW_KEY_Y, GLFW_KEY_9, GLFW_KEY_0, GLFW_KEY_ENTER)
      assert(Math.abs(Math.abs(thing(hand, "side").yaw) - Math.PI / 2) < 1e-4)
    },
    "Scale" -> { hand =>
      hand.click(onSide)
      hand.holding(GLFW_KEY_LEFT_SHIFT)(hand.click(onFront))
      pressAll(hand, GLFW_KEY_S, GLFW_KEY_2, GLFW_KEY_ENTER)
      assert(thing(hand, "side").scale == 2 && Math.abs(thing(hand, "front").scale - 2.4) < 1e-5)
      assert(thing(hand, "side").at == Pga3dPoint(4.5, 0, -1.5), "from the middle of the two")
    },
    "then X, Y, Z" -> { hand =>
      hand.click(onFront)
      pressAll(hand, GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_X, GLFW_KEY_1, GLFW_KEY_ENTER)
      val moved = thing(hand, "front").at
      assert(Math.abs(moved.x - Math.cos(0.5)) < 1e-3 && moved.y == 0 && Math.abs((moved - Pga3dPoint(0, 0, 3)).norm - 1) < 1e-3, moved)
      hand.press(GLFW_KEY_G)
      hand.press(KeyChord.shift(GLFW_KEY_Y))
      hand.x += 60
      hand.y -= 40
      hand.turn()
      hand.press(GLFW_KEY_ENTER)
      assert(thing(hand, "front").at.y == 0 && thing(hand, "front").at != moved)
    },
    "then digits" -> { hand =>
      hand.click(onSide)
      pressAll(hand, GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_1)
      assert(hand.editor.status.text.contains("[1]"), hand.editor.status.text)
      hand.press(GLFW_KEY_ESCAPE)
      assert(!deskOf(hand).hasChanges && deskOf(hand).scene.standing.node("side").places(0).pose.origin == Pga3dPoint(3, 0, 0))
      pressAll(hand, GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_MINUS, GLFW_KEY_1, GLFW_KEY_PERIOD, GLFW_KEY_5)
      hand.click()
      assert(thing(hand, "side").at == Pga3dPoint(1.5, 0, 0) && chosenOf(hand) == Set("side"), "the click is for the place, not for what is under it")
    },
    "the ball of a lamp" -> { hand =>
      val desk = deskOf(hand)
      desk.scene.put(desk.scene.layout.withThing(LayoutThing("lamp", LayoutLamp(candela = 800, outer = 0.7), Placement.at(-3, 3, 3, pitch = -Math.PI / 2))), "a lamp")
      desk.chosen.choose(scala.collection.immutable.ArraySeq("lamp"))
      val right = hand.editor.camera.viewpoint.groups(0).cameras(0).axisRight
      val across = Pga3dVector(right.x, 0, right.z).normalizedByNorm
      def ball(angle: Double): Pga3dPoint = Pga3dPoint(-3, 3 - 3 * Math.cos(angle), 3) + across * (3 * Math.sin(angle))

      hand.aim(ball(0.7))
      hand.turn(2)
      hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.aim(ball(1.05))
        hand.holding(GLFW_KEY_LEFT_CONTROL)(hand.turn(2))
        assert(hand.editor.desk.doing.startsWith("Cone: 120.0°"), hand.editor.desk.doing)
        hand.press(GLFW_KEY_ESCAPE)
      }
      assert(thing(hand, "lamp").lamp.nn.outer.nn == 0.7)
    },
    "the balls of a shape" -> { hand =>
      val desk = deskOf(hand)
      desk.scene.put(desk.scene.layout.withThing(LayoutThing("wall", LayoutShape(SolidShape.Box, Pga3dVector(4, 1, 1)), Placement.at(-3, 0, 3))), "a wall")
      desk.chosen.choose(scala.collection.immutable.ArraySeq("wall"))
      hand.aim(Pga3dPoint(-5, 0.5, 3))
      hand.turn(2)
      hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.aim(Pga3dPoint(-4.1, 0.5, 3))
        hand.holding(GLFW_KEY_LEFT_CONTROL)(hand.turn(2))
      }
      val pulled = thing(hand, "wall")
      assert(Math.abs(pulled.shape.nn.size.x - 3) < 0.2 && Math.abs(pulled.at.x + pulled.shape.nn.size.x / 2 + 1) < 1e-3, pulled.line)
    },
    "with Ctrl, Shift" -> { hand =>
      hand.click(onSide)
      pressAll(hand, GLFW_KEY_G, GLFW_KEY_X)
      hand.holding(GLFW_KEY_LEFT_CONTROL) {
        hand.x -= 80
        hand.turn()
        hand.press(GLFW_KEY_ENTER)
      }
      val at = thing(hand, "side").at
      assert(at != Pga3dPoint(3, 0, 0) && at.x == Math.rint(at.x))
    },
    "Whose axes they have" -> { hand =>
      hand.click(onFront)
      hand.turn()
      val before = hand.picture
      hand.press(GLFW_KEY_COMMA)
      hand.choose("of the thing")
      hand.turn(8 * 60)
      assert(deskOf(hand).hands.isAlongThing && hand.picture != before)
      deskOf(hand).hands.isAlongThing = false
    },
    "Which handles there are" -> { hand =>
      hand.click(onFront)
      hand.press(KeyChord.shift(GLFW_KEY_SPACE))
      hand.choose("rings")
      assert(deskOf(hand).hands.shown == ShownHandles.Turn)
      hand.press(KeyChord.shift(GLFW_KEY_SPACE))
      hand.choose("arrows")
      hand.aim(Pga3dPoint(0, 0.8, 3))
      hand.turn()
      hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.y -= 60
        hand.turn()
      }
      val at = thing(hand, "front").at
      assert(at.y > 0.3 && at.x == 0 && at.z == 3, at)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(hand.editor.status.text == "undone: move front" && thing(hand, "front").at.y == 0)
    },
    "The middle of the world" -> { hand =>
      hand.click(onFront)
      hand.press(KeyChord.alt(GLFW_KEY_G))
      assert(thing(hand, "front") == thing(hand, "front").copy(at = Pga3dPoint(0, 0, 0)) && thing(hand, "front").yaw == 0.5)
    },
    "Not turned" -> { hand =>
      hand.click(onFront)
      hand.press(KeyChord.alt(GLFW_KEY_R))
      assert(thing(hand, "front").yaw == 0 && thing(hand, "front").scale == 1.2)
    },
    "Its own size" -> { hand =>
      hand.click(onFront)
      hand.press(KeyChord.alt(GLFW_KEY_S))
      assert(thing(hand, "front").yaw == 0.5 && thing(hand, "front").scale == 1)
    },
    "Down to what is below" -> { hand =>
      hand.click(onSide)
      pressAll(hand, GLFW_KEY_G, GLFW_KEY_Y, GLFW_KEY_3, GLFW_KEY_ENTER)
      hand.press(GLFW_KEY_END)
      assert(thing(hand, "side").at == Pga3dPoint(3, 0, 0) && thing(hand, "side").yaw == 0)
      pressAll(hand, GLFW_KEY_G, GLFW_KEY_Y, GLFW_KEY_MINUS, GLFW_KEY_PERIOD, GLFW_KEY_4, GLFW_KEY_ENTER)
      hand.press(GLFW_KEY_END)
      assert(thing(hand, "side").at == Pga3dPoint(3, 0, 0), "out of the ground")

      val stacked = layoutOf(hand).withThing(thing(hand, "back").copy(at = Pga3dPoint(0, 3, 3)))
        .withThing(thing(hand, "front").copy(at = Pga3dPoint(0, 1, 3))).withThing(thing(hand, "start").copy(at = Pga3dPoint(100, 1, 0)))
      deskOf(hand).scene.put(stacked, "stack")
      deskOf(hand).chosen.choose(scala.collection.immutable.ArraySeq("start", "back", "front"))
      hand.press(GLFW_KEY_END)
      assert(thing(hand, "front").at.y == 0 && thing(hand, "back").at.y == 1.2 && thing(hand, "start").at.y == 1)
      assert(hand.editor.status.text.startsWith("2 of 3 things"))
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(layoutOf(hand) eq stacked)
      deskOf(hand).chosen.choose(scala.collection.immutable.ArraySeq("start"))
      hand.press(GLFW_KEY_END)
      assert((layoutOf(hand) eq stacked) && hand.editor.status.text == "nothing is below start")
    },
    "Rename…" -> { hand =>
      hand.click(onFront)
      hand.press(GLFW_KEY_F2)
      hand.choose("side")
      assert(layoutOf(hand).text == text, "that is another one")
      hand.press(GLFW_KEY_F2)
      hand.press(GLFW_KEY_ENTER)
      assert(hand.editor.menu.isOpen, "a thing has a name")
      hand.choose(" red one ")
      assert(chosenOf(hand) == Set("red one") && thing(hand, "red one").yaw == 0.5 && !layoutOf(hand).things.contains("front"))
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(layoutOf(hand).text == text)
    },
    "Into a group…" -> { hand =>
      hand.click(onFront)
      hand.press(GLFW_KEY_M)
      hand.choose("stones")
      hand.click(onSide)
      hand.press(GLFW_KEY_M)
      hand.choose("ston")
      assert(Seq("front", "side").forall(thing(hand, _).group.nn == "stones"))
      hand.press(GLFW_KEY_M)
      hand.write("ston")
      hand.press(GLFW_KEY_DOWN)
      hand.press(GLFW_KEY_ENTER)
      assert(thing(hand, "side").group.nn == "ston", "a new one")
      hand.press(GLFW_KEY_M)
      hand.choose("none")
      assert(thing(hand, "side").group == null)
      hand.press(GLFW_KEY_M)
      hand.press(GLFW_KEY_ENTER)
      assert(thing(hand, "side").group.nn == "stones")
    },
    "All of its group" -> { hand =>
      hand.click(onFront)
      hand.press(KeyChord.shift(GLFW_KEY_G))
      assert(chosenOf(hand) == Set("front") && hand.editor.status.text.contains("of no group"))
      hand.holding(GLFW_KEY_LEFT_SHIFT)(hand.click(onSide))
      hand.press(GLFW_KEY_M)
      hand.choose("stones")
      hand.click(onFront)
      hand.press(KeyChord.shift(GLFW_KEY_G))
      assert(chosenOf(hand) == Set("front", "side"))
    },
    "The chosen alone" -> { hand =>
      val desk = deskOf(hand)
      desk.states.hide("back")
      hand.click(onFront)
      val before = hand.editor.camera.orbit.view
      hand.press(GLFW_KEY_SLASH)
      hand.turn(60)
      assert(Seq("back", "side", "slab").forall(!desk.scene.standing.node(_).isSeen) && desk.scene.standing.node("front").isSeen)
      assert(hand.editor.camera.orbit.view.distance < before.distance / 2 && !desk.hasChanges)
      hand.press(GLFW_KEY_DELETE)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(!desk.scene.standing.node("slab").isSeen)
      hand.press(GLFW_KEY_KP_DIVIDE)
      hand.turn(60)
      assert(desk.scene.standing.node("side").isSeen && desk.scene.standing.node("slab").isSeen && !desk.scene.standing.node("back").isSeen, "what was hidden stays so")
      assert(Math.abs(hand.editor.camera.orbit.view.distance - before.distance) < 1e-6)
    },
    "Duplicate and move" -> { hand =>
      hand.click(onFront)
      hand.click()
      assert(chosenOf(hand) == Set("back"))
      hand.press(KeyChord.shift(GLFW_KEY_D))
      pressAll(hand, GLFW_KEY_X, GLFW_KEY_4, GLFW_KEY_ENTER)
      val copy = thing(hand, deskOf(hand).chosen.active.nn)
      assert(copy.name.matches("back-[a-z2-9]{4}") && copy.at == Pga3dPoint(4, 0, -1) && copy.own.nn.text.contains("door") && thing(hand, "back").at.x == 0)
      hand.press(KeyChord.alt(GLFW_KEY_D))
      hand.press(GLFW_KEY_ESCAPE)
      val second = thing(hand, deskOf(hand).chosen.active.nn)
      assert(second.name != copy.name && second.at == copy.at && layoutOf(hand).things.size == 7, "Esc leaves the copy where it is, as in Blender")
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(layoutOf(hand).text == text)
      deskOf(hand).scene.put(layoutOf(hand).withThing(thing(hand, "back").copy(name = "wall-left")).withoutThing("back"), "a name")
      deskOf(hand).chosen.choose(ArraySeq("wall-left"))
      hand.press(KeyChord.shift(GLFW_KEY_D))
      assert(deskOf(hand).chosen.active.nn.matches("wall-left-[a-z2-9]{4}"), "a word of four letters is no ending of ours")
      hand.press(GLFW_KEY_ESCAPE)
    },
    "Delete" -> { hand =>
      hand.click(onSide)
      hand.press(GLFW_KEY_DELETE)
      assert(!layoutOf(hand).things.contains("side") && chosenOf(hand).isEmpty)
      hand.press(GLFW_KEY_DELETE)
      assert(hand.editor.status.text.startsWith("nothing is chosen"))
    },
    "Delete, asked before…" -> { hand =>
      hand.click(onSide)
      hand.press(GLFW_KEY_X)
      hand.press(GLFW_KEY_ESCAPE)
      assert(layoutOf(hand).things.contains("side"))
      hand.press(GLFW_KEY_X)
      hand.press(GLFW_KEY_ENTER)
      assert(!layoutOf(hand).things.contains("side"))
    },
    "Hide" -> { hand =>
      hand.click(onFront)
      hand.press(GLFW_KEY_H)
      hand.click(onFront)
      assert(chosenOf(hand) == Set("back") && !deskOf(hand).hasChanges, "it is for the eye alone")
    },
    "Hide the others" -> { hand =>
      hand.click(onFront)
      hand.press(KeyChord.shift(GLFW_KEY_H))
      assert(Seq("back", "side", "start").forall(deskOf(hand).states.isHidden) && !deskOf(hand).states.isHidden("front") && !deskOf(hand).states.isHidden("slab"))
      assert(!deskOf(hand).scene.standing.node("side").isSeen)
    },
    "Show all that is hidden" -> { hand =>
      hand.click(onFront)
      hand.press(GLFW_KEY_H)
      hand.press(KeyChord.alt(GLFW_KEY_H))
      assert(chosenOf(hand) == Set("front") && deskOf(hand).scene.standing.node("front").isSeen)
    },
    "Lock" -> { hand =>
      hand.click(onFront)
      hand.press(GLFW_KEY_L)
      hand.click(onFront)
      assert(chosenOf(hand) == Set("back"))
      hand.press(GLFW_KEY_A)
      assert(!chosenOf(hand).contains("front"))
    },
    "Unlock all" -> { hand =>
      hand.press(KeyChord.alt(GLFW_KEY_L))
      hand.click(Pga3dPoint(-1.6, 0, 5))
      assert(chosenOf(hand) == Set("slab"))
    },
    "An hour later" -> { hand =>
      hand.press(GLFW_KEY_RIGHT_BRACKET)
      assert(layoutOf(hand).sky.nn.hour == 11)
      deskOf(hand).scene.put(layoutOf(hand).withSky(layoutOf(hand).sky.nn.copy(hour = 22.7)), "an evening")
      hand.press(GLFW_KEY_RIGHT_BRACKET)
      assert(layoutOf(hand).sky.nn.hour == 23.7 && deskOf(hand).scene.lastStep.nn == "the sun of 23:42")
      hand.press(GLFW_KEY_RIGHT_BRACKET)
      assert(layoutOf(hand).sky.nn.hour == 0.7)
    },
    "An hour earlier" -> { hand =>
      hand.press(GLFW_KEY_LEFT_BRACKET)
      assert(layoutOf(hand).sky.nn.hour == 9)
    },
    "The panel of numbers" -> { hand =>
      hand.press(GLFW_KEY_N)
      assert(deskOf(hand).panel.isOpen)
    },
    "Undo" -> { hand =>
      hand.click(onSide)
      hand.press(GLFW_KEY_DELETE)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(layoutOf(hand).text == text && !deskOf(hand).hasChanges && hand.editor.status.text == "undone: delete side")
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(hand.editor.status.text == "nothing to undo")
    },
    "Redo" -> { hand =>
      hand.click(onSide)
      hand.press(GLFW_KEY_DELETE)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      hand.press(KeyChord(GLFW_KEY_Z, isCtrl = true, isShift = true))
      assert(!layoutOf(hand).things.contains("side"))
    },
    "Collect into a folder…" -> { hand =>
      hand.press(GLFW_KEY_F3)
      hand.choose("collect")
      assert(hand.editor.files.isOpen)
      hand.turn(3)
      hand.pressInPanel(ImGuiKey.Escape)
      assert(!hand.editor.files.isOpen && !hand.editor.collector.isGoingOn)
    },
    "Save as…" -> { hand =>
      hand.press(KeyChord(GLFW_KEY_S, isCtrl = true, isShift = true))
      assert(hand.editor.files.isOpen && !hand.editor.menu.isOpen)
      hand.pressInPanel(ImGuiKey.Escape)
      assert(!hand.editor.files.isOpen)
    },
    "Save" -> { hand =>
      val written = deskOf(hand).scene.file.nn
      hand.click(onSide)
      hand.press(GLFW_KEY_DELETE)
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(Files.readString(written) == text.linesWithSeparators.filterNot(_.contains("\"side\"")).mkString && !deskOf(hand).hasChanges)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(deskOf(hand).hasChanges)
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(Files.readString(written) == text, "undone to the start it is the first file to the letter")
    })

  private def pressAll(hand: EditorHand, keys: Int*): Unit = keys.foreach(hand.press(_))

  private def drag(hand: EditorHand, from: Pga3dPoint, to: Pga3dPoint): Unit = {
    hand.aim(from)
    hand.turn()
    hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
      hand.turn()
      hand.aim(to)
      hand.turn()
    }
  }

  cardTest("each row of the table does what it says") { card =>
    val shelf = newFolder()
    Files.copy(carFile(), shelf.resolve("car.gltf"))
    editing(card, file(), models = shelf) { hand =>
      hand.turn(3)
      val desk = deskOf(hand)
      val corners = desk.box.nn.vertices.iterator.map(hand.app.onDisplay(hand.editor.camera.viewpoint, _).nn).toSeq
      assert(corners.forall(place => place.x > 0.1 && place.x < 0.9 && place.y > 0.05 && place.y < 0.95) && corners.map(_.x).max - corners.map(_.x).min > 0.5, "what stands on the slab fills the first view")
      val rows = desk.parts.flatMap(_.rows).map { case command: EditorCommand => command.name; case row: EngineKeys => row.keys }
      assert(rows.toSet == checks.keySet)
      for (row <- rows) withClue(s"$row: ") {
        begin(hand)
        checks(row)(hand)
      }
      hand.press(GLFW_KEY_F3)
      assert(hand.editor.menu.offered.exists(_.hint == "/, numpad /"))
      hand.choose("all keys")
      hand.turn(2)
      assert(hand.editor.help.isOpen)
    }
  }
}
