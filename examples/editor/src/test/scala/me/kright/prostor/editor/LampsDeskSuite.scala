package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.layout.StandingLayout
import me.kright.prostor.model.Placement
import me.kright.prostor.scenefile.{Layout, LayoutLamp, LayoutThing}
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Files
import scala.collection.immutable.ArraySeq

/** lamps that stand in a scene by themselves */
class LampsDeskSuite extends EditorTests {
  private val yard = """{"layout":1}
    |{"model":"lantern","file":"lantern.gltf","lamps":[{"candela":60,"kelvin":2700}]}
    |{"thing":"cone","lamp":{"candela":800,"kelvin":2700,"inner":0.5236,"outer":0.7854},"at":[2,3,0],"pitch":-1.5708}
    |{"thing":"lantern-1","model":"lantern","at":[-3,0,-3]}
    |{"thing":"lantern-2","model":"lantern","at":[-4,0,-3]}
    |{"thing":"round","lamp":{"candela":100,"kelvin":2700},"at":[5,2,0]}
    |{"thing":"slab","box":[40,0.2,40],"at":[0,-0.2,0]}
    |{"thing":"wall","box":[4,4,0.2],"at":[2,0,-2]}
    |""".stripMargin

  private def lit(card: VulkanPhysicalDevice)(body: EditorHand => Unit): Unit = {
    val file = newFolder().resolve("yard.jsonl")
    Files.writeString(file, yard)
    TestBoxFile.write(file.resolveSibling("lantern.gltf"), Pga3dVector(0.2, 0.4, 0.2))
    editing(card, file) { hand =>
      hand.turn(3)
      assert(deskOf(hand).scene.layout.text == yard)
      hand.look(from = Pga3dPoint(-5, 6, 12), to = Pga3dPoint(0, 1, 0))
      body(hand)
    }
  }

  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  private def layoutOf(hand: EditorHand): Layout = deskOf(hand).scene.layout

  private def shownLamp(hand: EditorHand, name: String): LayoutLamp = deskOf(hand).scene.standing.layout.thing(name).lamp.nn

  private def isAt(a: Pga3dPoint, b: Pga3dPoint, off: Double): Boolean = (a - b).norm < off

  private def undoAll(hand: EditorHand): Unit = {
    while (deskOf(hand).scene.lastStep != null) hand.press(KeyChord.ctrl(GLFW_KEY_Z))
    assert(layoutOf(hand).text == yard && !deskOf(hand).hasChanges)
  }

  private def key(hand: EditorHand, key: Int): Unit = for (isDown <- Seq(true, false)) hand.turnWith(ImGui.getIO.addKeyEvent(key, isDown))

  /** into the field of the panel that so many come before; `last` is the one that was written before it */
  private def write(hand: EditorHand, field: Int, text: String, last: Int = 0): Unit = {
    hand.turnWith(ImGui.setWindowFocus("editor/scene"))
    for (_ <- last to field) key(hand, ImGuiKey.Tab)
    hand.turnWith(ImGui.getIO.addInputCharactersUTF8(text))
    key(hand, ImGuiKey.Enter)
    hand.turn(2)
  }

  cardTest("Shift+A, `lamp`: it hangs 3 m above what is under the mouse and shines there at once, a click or Enter puts it, Esc does not, and Ctrl+Z gives the first file") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      for ((typed, isCone) <- Seq("lamp" -> true, "spot" -> true, "lamp all" -> false, "bulb" -> false)) {
        hand.press(KeyChord.shift(GLFW_KEY_A))
        hand.choose(typed)
        hand.aim(Pga3dPoint(-1.3, 0, 1.2))
        hand.turn(2)
        val name = desk.hanging.hanging.nn
        assert(isAt(desk.scene.standing.node(name).inWorld().pose.origin, Pga3dPoint(-1.3, 3, 1.2), 0.02))
        if (isCone) hand.press(GLFW_KEY_ENTER) else hand.click()
        val lamp = layoutOf(hand).thing(name)
        assert((lamp.lamp.nn.outer != null) == isCone && lamp.pitch == -1.5708 && desk.chosen.names == ArraySeq(name) && name.startsWith("lamp-"), lamp.line)
        assert(isAt(lamp.at, Pga3dPoint(-1.3, 3, 1.2), 0.02) && (lamp.place.pose.axisZ - Pga3dVector(0, -1, 0)).norm < 1e-4)
      }
      val put = layoutOf(hand)
      hand.press(KeyChord.shift(GLFW_KEY_A))
      hand.choose("lamp")
      hand.holding(GLFW_KEY_LEFT_CONTROL) {
        hand.aim(Pga3dPoint(-1.3, 0, 1.2))
        hand.turn(2)
      }
      assert(isAt(desk.scene.standing.node(desk.hanging.hanging.nn).inWorld().pose.origin, Pga3dPoint(-1, 3, 1), 1e-6))
      hand.press(GLFW_KEY_ESCAPE)
      assert((layoutOf(hand) eq put) && desk.scene.standing.layout.things.size == put.things.size)
      undoAll(hand)
    }
  }

  cardTest("a click on the mark of a lamp takes it, a rectangle too, behind a wall as well; not when it is hidden or locked, nor while the marks are switched off") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      val cone = Pga3dPoint(2, 3, 0)

      def taken(from: Pga3dPoint): Seq[String] = {
        desk.chosen.choose(ArraySeq.empty)
        hand.look(from, to = Pga3dPoint(3.5, 2, 0))
        hand.click(cone)
        // the next click there is not one that takes what is behind
        val names = desk.chosen.names
        hand.turn()
        names
      }

      val (front, behindWall) = (Pga3dPoint(2, 5, 12), Pga3dPoint(2, 3, -12))
      assert(taken(front) == Seq("cone") && taken(behindWall) == Seq("cone"))
      def within: Seq[String] = desk.sight.within(hand.editor.camera.viewpoint, hand.x - 5, hand.y - 5, hand.x + 5, hand.y + 5)

      assert(within.contains("cone"))
      hand.press(KeyChord(GLFW_KEY_Z, isAlt = true, isShift = true))
      assert(!desk.sight.areMarksShown && taken(front) == Seq("wall") && taken(behindWall) == Seq("wall") && !within.contains("cone"))
      hand.press(KeyChord(GLFW_KEY_Z, isAlt = true, isShift = true))
      assert(taken(front) == Seq("cone"))
      hand.press(GLFW_KEY_L)
      assert(taken(front) == Seq("wall"))
      hand.press(KeyChord.alt(GLFW_KEY_L))
      assert(taken(front) == Seq("cone"))
      hand.press(GLFW_KEY_H)
      assert(taken(front) == Seq("wall") && desk.states.isHidden("cone"))
      hand.press(KeyChord.alt(GLFW_KEY_H))
      assert(taken(front) == Seq("cone") && !desk.hasChanges)
    }
  }

  cardTest("by day too the mark is in the picture, a chosen lamp has its cone there, and none is with the marks switched off") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      hand.watch()
      desk.hands.shown = ShownHandles.None
      desk.panel.isOpen = false
      def near(point: Pga3dPoint): Seq[Int] = {
        hand.aim(point)
        val (x, y) = (hand.x.toInt, hand.y.toInt)
        val shown = hand.shown
        for (dx <- -3 to 3; dy <- -3 to 3) yield shown.getRGB(x + dx, y + dy)
      }
      /** more than an eye that gets used to the light makes of it */
      def isOther(now: Seq[Int], before: Seq[Int]): Boolean =
        now.zip(before).exists((a, b) => Seq(0, 8, 16).exists(shift => Math.abs((a >> shift & 255) - (b >> shift & 255)) > 8))

      val edge = Pga3dPoint(2, 3 - 3 * Math.cos(0.7854), 3 * Math.sin(0.7854))
      hand.turn(3)
      val (mark, ground) = (near(Pga3dPoint(2, 3, 0)), near(edge))
      desk.chosen.choose(ArraySeq("cone"))
      hand.turn(2)
      assert(isOther(near(edge), ground), "the cone")
      hand.press(KeyChord(GLFW_KEY_Z, isAlt = true, isShift = true))
      hand.turn(2)
      assert(isOther(near(Pga3dPoint(2, 3, 0)), mark), "no mark")
      assert(!isOther(near(edge), ground), "no cone")
    }
  }

  cardTest("the ball at the edge opens the cone, seen while it is dragged, and is one step; Esc gives it back; the falling keeps its share") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      desk.panel.isOpen = false
      desk.chosen.choose(ArraySeq("cone"))
      hand.turn(2)
      val right = hand.editor.camera.viewpoint.groups(0).cameras(0).axisRight
      val across = Pga3dVector(right.x, 0, right.z).normalizedByNorm

      def ball(angle: Double): Pga3dPoint = Pga3dPoint(2, 3, 0) + Pga3dVector(0, -1, 0) * (3 * Math.cos(angle)) + across * (3 * Math.sin(angle))

      def drag(from: Double, to: Double)(before: => Unit): Unit = {
        hand.aim(ball(from))
        hand.turn(2)
        hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
          hand.turn()
          hand.aim(ball(to))
          hand.turn(2)
          before
        }
        hand.turn()
      }

      drag(0.7854, 1.1) {
        assert(hand.editor.desk.doing.startsWith("Cone: 126."), hand.editor.desk.doing)
        assert(Math.abs(shownLamp(hand, "cone").outer.nn - 1.1) < 2e-3 && layoutOf(hand).text == yard)
        assert(Math.abs(desk.scene.standing.lamp("cone").nn.lamp.beam.outer - 1.1) < 2e-3)
        hand.press(GLFW_KEY_ESCAPE)
      }
      assert(layoutOf(hand).text == yard && shownLamp(hand, "cone").outer.nn == 0.7854 && desk.scene.lastStep == null)

      drag(0.7854, 1.1)(())
      val lamp = layoutOf(hand).thing("cone").lamp.nn
      assert(Math.abs(lamp.outer.nn - 1.1) < 2e-3 && Math.abs(lamp.inner / lamp.outer.nn - 0.5236 / 0.7854) < 1e-3 && desk.scene.lastStep.nn == "open cone")
      undoAll(hand)
    }
  }

  cardTest("a lamp is moved, turned, copied, named, grouped, let down and deleted as any thing; S tells that it has no size, and takes several apart without a change of their light") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      desk.chosen.choose(ArraySeq("cone"))
      val light = layoutOf(hand).thing("cone").lamp
      hand.press(GLFW_KEY_S)
      assert(!desk.hands.isHeld && hand.editor.status.text.contains("has no size"))
      for (key <- Seq(GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_2, GLFW_KEY_ENTER, GLFW_KEY_R, GLFW_KEY_X, GLFW_KEY_3, GLFW_KEY_0, GLFW_KEY_ENTER)) hand.press(key)
      assert(isAt(layoutOf(hand).thing("cone").at, Pga3dPoint(4, 3, 0), 1e-6) && Math.abs(layoutOf(hand).thing("cone").pitch + 1.5708) > 0.3)
      hand.press(GLFW_KEY_END)
      assert(Math.abs(layoutOf(hand).thing("cone").at.y) < 1e-3)

      hand.press(KeyChord.shift(GLFW_KEY_D))
      for (key <- Seq(GLFW_KEY_Y, GLFW_KEY_1, GLFW_KEY_ENTER)) hand.press(key)
      val copy = desk.chosen.active.nn
      assert(copy != "cone" && layoutOf(hand).thing(copy).lamp == light)
      hand.press(GLFW_KEY_F2)
      hand.choose("porch")
      hand.press(GLFW_KEY_M)
      hand.choose("house")
      assert(layoutOf(hand).thing("porch").lamp == light && layoutOf(hand).thing("porch").group.nn == "house" && desk.scene.standing.lamp("porch") != null)

      desk.chosen.choose(ArraySeq("cone", "round"))
      val apart = (layoutOf(hand).thing("round").at - layoutOf(hand).thing("cone").at).norm
      for (key <- Seq(GLFW_KEY_S, GLFW_KEY_2, GLFW_KEY_ENTER)) hand.press(key)
      assert(Math.abs((layoutOf(hand).thing("round").at - layoutOf(hand).thing("cone").at).norm - 2 * apart) < 1e-3)
      assert(layoutOf(hand).thing("cone").lamp == light && layoutOf(hand).thing("cone").scale == 1)
      hand.press(GLFW_KEY_DELETE)
      assert(!layoutOf(hand).things.contains("cone") && !layoutOf(hand).things.contains("round"))
      undoAll(hand)
      assert(desk.scene.standing.lamp("cone") != null)
    }
  }

  /** a mouse over the panel, so far to the right of its left side and down from its top, which is under the bar of menus */
  private def mouse(hand: EditorHand, right: Double, down: Double, isDown: Boolean): Unit = hand.turnWith {
    ImGui.getIO.addMousePosEvent((hand.app.width - 420 + right).toFloat, (ImGui.getMainViewport.getWorkPosY + down).toFloat)
    ImGui.getIO.addMouseButtonEvent(0, isDown)
  }

  private def clickPanel(hand: EditorHand, right: Double, down: Double): Unit = {
    for (isDown <- Seq(false, true, false)) mouse(hand, right, down, isDown)
    hand.turn(2)
  }

  cardTest("in the panel a click turns warmth into the same colour and back, a cone into all around and back, and the reach into a number and back, each one step") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      desk.chosen.choose(ArraySeq("cone"))
      hand.turn(2)
      def lamp: LayoutLamp = layoutOf(hand).thing("cone").lamp.nn

      def step(name: String, right: Double, down: Double)(isDone: LayoutLamp => Boolean): Unit = {
        val before = layoutOf(hand)
        clickPanel(hand, right, down)
        assert(isDone(lamp) && desk.scene.lastStep.nn == name, s"$name: ${layoutOf(hand).thing("cone").line}, ${desk.scene.lastStep}")
        val after = layoutOf(hand)
        hand.press(KeyChord.ctrl(GLFW_KEY_Z))
        assert(layoutOf(hand) eq before)
        hand.press(KeyChord(GLFW_KEY_Z, isCtrl = true, isShift = true))
        assert(layoutOf(hand) eq after)
        hand.turn(2)
      }

      val light = StandingLayout.lampOf(lamp).color
      step("colour of cone", right = 94, down = 306) { now =>
        val color = StandingLayout.lampOf(now).color
        now.kelvin == null && now.color != null && Math.abs(color.r - light.r) + Math.abs(color.g - light.g) + Math.abs(color.b - light.b) < 1e-3
      }
      step("warmth of cone", right = 19, down = 306)(now => now.kelvin.nn == 2700 && now.color == null)
      step("reach of cone", right = 10, down = 456)(now => Math.abs(now.reach.nn - 28.28) < 1e-6)
      step("reach of cone", right = 10, down = 456)(_.reach == null)
      step("cone of cone", right = 10, down = 356)(now => now.outer == null && now.inner == 0)
      step("cone of cone", right = 10, down = 356)(now => Math.abs(now.outer.nn - Math.PI / 4) < 1e-5)
      undoAll(hand)
    }
  }

  cardTest("a number that the mouse drags is seen on its way, and one step when it is let go") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      desk.chosen.choose(ArraySeq("cone"))
      hand.turn(2)
      for ((name, down, value) <- Seq[(String, Double, LayoutLamp => Double)](("strength of cone", 232, _.candela), ("cone of cone", 381, _.outer.nn), ("warmth of cone", 331, _.kelvin.nn))) {
        val before = layoutOf(hand)
        val first = value(before.thing("cone").lamp.nn)
        mouse(hand, right = 60, down, isDown = false)
        mouse(hand, right = 60, down, isDown = true)
        val seen = for (way <- 10 to 50 by 10) yield {
          mouse(hand, right = 60 + way, down, isDown = true)
          assert(layoutOf(hand) eq before)
          value(shownLamp(hand, "cone"))
        }
        assert(seen.distinct.size > 2 && seen.last > first, s"$name: $seen")
        hand.turn()
        val last = value(shownLamp(hand, "cone"))
        mouse(hand, right = 110, down, isDown = false)
        hand.turn(2)
        assert(value(layoutOf(hand).thing("cone").lamp.nn) == last && desk.scene.lastStep.nn == name)
        hand.press(KeyChord.ctrl(GLFW_KEY_Z))
        assert(layoutOf(hand) eq before)
        hand.turn(2)
      }
      undoAll(hand)
    }
  }

  cardTest("in the panel the strength, the warmth, the edge and the fall of one lamp are typed, each a step") { card =>
    lit(card) { hand =>
      deskOf(hand).chosen.choose(ArraySeq("cone"))
      hand.turn(2)
      val fields = Seq[(Int, String, LayoutLamp => Double, Double)](
        (6, "1234.56", _.candela, 1234.6), (7, "4000", _.kelvin.nn, 4000), (8, "60", _.outer.nn, 0.5236), (9, "20", _.inner, 0.17453), (10, "7", _.reach.nn, 7))
      for ((field, typed, value, wanted) <- fields) {
        val before = layoutOf(hand)
        write(hand, field, typed, last = if (field == 6) 0 else field - 1)
        assert(Math.abs(value(layoutOf(hand).thing("cone").lamp.nn) - wanted) < 1e-5, s"$typed: ${layoutOf(hand).thing("cone").line}")
        val step = deskOf(hand).scene.lastStep
        hand.press(KeyChord.ctrl(GLFW_KEY_Z))
        assert(layoutOf(hand).text == before.text && step != null && step.endsWith("of cone"))
        hand.press(KeyChord(GLFW_KEY_Z, isCtrl = true, isShift = true))
      }
      undoAll(hand)
    }
  }

  cardTest("a number is for all chosen lamps at once, as one step, and leaves a wall among them as it is; of a model it is for all its things") { card =>
    lit(card) { hand =>
      val desk = deskOf(hand)
      desk.chosen.choose(ArraySeq("wall", "round", "cone"))
      desk.panel.numbers.isForAll = true
      hand.turn(2)
      write(hand, field = 6, "500")
      assert(Seq("cone", "round").forall(name => layoutOf(hand).thing(name).lamp.nn.candela == 500 && desk.scene.standing.lamp(name).nn.lamp.beam.candela == 500))
      assert(layoutOf(hand).thing("wall") == Layout.parse(yard).thing("wall") && layoutOf(hand).thing("cone").lamp.nn.outer.nn == 0.7854 && layoutOf(hand).thing("round").lamp.nn.outer == null)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(layoutOf(hand).text == yard)

      desk.chosen.choose(ArraySeq("lantern-1"))
      hand.turn(2)
      write(hand, field = 7, "90")
      assert(layoutOf(hand).model("lantern").lamps(0).candela == 90 && layoutOf(hand).thing("lantern-1") == Layout.parse(yard).thing("lantern-1"))
      assert(hand.app.explain(desk.scene.standing.node("lantern-2")).notes.exists(_.contains("gives 90.0 cd")))
      undoAll(hand)
    }
  }
}
