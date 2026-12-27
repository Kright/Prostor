package me.kright.prostor.monitors

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.imgui.ImGuiTestScreen
import me.kright.prostor.view.DisplayArea
import me.kright.prostor.vulkan.{VulkanDeviceSuite, VulkanTestProcess}

import scala.collection.immutable.ArraySeq
import scala.util.Using

class RigPanelSuite extends VulkanDeviceSuite {
  private inline val side = 560
  private val oneWindow = ArraySeq(DisplayArea(0, 0, 7680, 1440))
  private val threeWindows = ArraySeq.fill(3)(DisplayArea(0, 0, 2560, 1440))

  private def turn(screen: ImGuiTestScreen, panel: RigPanel, rig: MonitorRig, windows: ArraySeq[DisplayArea], fovY: Double | Null): MonitorRig = {
    var told = rig
    screen.frame {
      ImGui.setNextWindowPos(0f, 0f)
      ImGui.setNextWindowSize(side.toFloat, side.toFloat)
      if (ImGui.begin("rig")) told = panel.draw(rig, windows, fovY)
      ImGui.end()
    }
    told
  }

  private def click(screen: ImGuiTestScreen, x: Int, y: Int)(turn: => Unit): Unit = for (isDown <- ArraySeq(true, false)) {
    screen.panels.makeCurrent()
    ImGui.getIO.addMousePosEvent(x.toFloat, y.toFloat)
    ImGui.getIO.addMouseButtonEvent(0, isDown)
    turn
  }

  /** all changes that clicks over the whole panel make, each from `start` or from the one before */
  private def clicked(screen: ImGuiTestScreen, start: MonitorRig, windows: ArraySeq[DisplayArea], startsAnew: Boolean = false, fovY: Double | Null = null): ArraySeq[(MonitorRig, MonitorRig)] = {
    val panel = new RigPanel(null)
    val changes = ArraySeq.newBuilder[(MonitorRig, MonitorRig)]
    var rig = start
    for (y <- 24 until side by 12) {
      if (startsAnew) rig = start
      for (x <- 8 until 540 by 24) click(screen, x, y) {
        val told = turn(screen, panel, rig, windows, fovY)
        if (told != rig) changes += rig -> told
        rig = told
      }
    }
    changes.result()
  }

  private def rigs(changes: ArraySeq[(MonitorRig, MonitorRig)]): Set[MonitorRig] = changes.map(_._2).toSet

  test("a panel is made before any ImGuiPanels and does not load ImGui past them") {
    assert(VulkanTestProcess.run(RigPanelProbe).text == "made")
  }

  deviceTest("clicks all over the panel reach every number of a rig, and none of them is refused") {
    Using.resource(new ImGuiTestScreen(side, side)) { screen =>
      val ofOne = rigs(clicked(screen, MonitorRig(), oneWindow))
      val seen = ofOne ++ rigs(clicked(screen, MonitorRig(), threeWindows))
      for (number <- 0 until MonitorRig().productArity) {
        val values = seen.map(rig => Option(rig.productElement(number)).toString)
        assert(values.size >= (if (number == 0) 3 else 4), MonitorRig().productElementName(number))
      }
      assert(ofOne.exists(rig => rig.leftTurn != rig.rightTurn), "each side is told by itself after a click")
    }
  }

  deviceTest("sides that differ are turned one by one; with a window for each monitor there is no count and nothing hidden") {
    Using.resource(new ImGuiTestScreen(side, side)) { screen =>
      val uneven = MonitorRig(MonitorCount.Three, leftTurn = 0.3, rightTurn = 0.8)
      val seen = rigs(clicked(screen, uneven, threeWindows, startsAnew = true))
      assert(seen.count(_.copy(leftTurn = 0.3) == uneven) >= 4 && seen.count(_.copy(rightTurn = 0.8) == uneven) >= 4)
      assert(seen.forall(rig => rig == MonitorRig() || (rig.count == MonitorCount.Three && rig.hiddenPixels == 0)))
    }
  }

  deviceTest("no number is idle: each that is changed changes the picture, for a program that looks at the true size and for one with an angle of its own") {
    Using.resource(new ImGuiTestScreen(side, side)) { screen =>
      for (fovY <- ArraySeq[Double | Null](null, 0.6); isAnew <- ArraySeq(true, false)) {
        /** the ways to the corners: a picture is the same if they are, however large it is */
        def seenBy(rig: MonitorRig): ArraySeq[Pga3dVector] = {
          val displays = if (fovY == null) rig.displays(threeWindows) else rig.displaysAt(fovY, threeWindows)
          for (display <- displays.screens; (x, y) <- ArraySeq((-1, -1), (1, 1))) yield (display.pointAt(x, y) - displays.head).normalizedByNorm
        }
        val changes = clicked(screen, MonitorRig(), threeWindows, startsAnew = isAnew, fovY)
        assert(changes.size > 50)
        for ((before, after) <- changes) assert(seenBy(before).lazyZip(seenBy(after)).exists((a, b) => (a - b).norm > 1e-10), s"$fovY: $before, $after")
      }
    }
  }

  deviceTest("a field of view is typed; the distance goes on from the picture that is seen, and the true size is back by a click") {
    Using.resource(new ImGuiTestScreen(side, side)) { screen =>
      def angle(rig: MonitorRig): Double = {
        val middle = rig.displaysAt(0.6, threeWindows).screens(1)
        Math.toDegrees(2 * Math.atan(middle.halfUp.norm / middle.center.z))
      }
      val panel = new RigPanel(null)
      val typed = (24 until 120 by 6).map { y =>
        var rig = MonitorRig()
        click(screen, x = 295, y) { rig = turn(screen, panel, rig, threeWindows, 0.6) }
        for (letter <- "50") ImGui.getIO.addInputCharacter(letter)
        rig = turn(screen, panel, rig, threeWindows, 0.6)
        // the field is left by a click beside it
        click(screen, x = side - 20, y = side - 20) { rig = turn(screen, panel, rig, threeWindows, 0.6) }
        rig
      }
      val wide = typed.find(rig => Math.abs(angle(rig) - 50) < 1e-3)
      assert(wide.nonEmpty && wide.get.distance == 0.7 && wide.get.scaleOfOne == null, typed)

      val changes = clicked(screen, wide.get, threeWindows, startsAnew = true, fovY = 0.6)
      val nearer = changes.map(_._2).filter(rig => rig.distance < 0.7 && rig.width == 0.6)
      assert(nearer.nonEmpty && nearer.forall(rig => rig == wide.get.copy(distance = rig.distance) && angle(rig) > 50))
      assert(changes.exists(_._2 == wide.get.copy(scaleOfThree = 1)))
    }
  }
}
