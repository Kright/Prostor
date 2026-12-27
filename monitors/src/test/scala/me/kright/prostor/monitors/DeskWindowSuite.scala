package me.kright.prostor.monitors

import me.kright.prostor.glfw.{GlfwSuite, GlfwWindow}
import me.kright.prostor.view.DisplayArea
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq
import scala.sys.process.Process

/** Takes the whole screen, so it runs where it is asked to, as `GlfwFullScreenSuite`: `PROSTOR_FULL_SCREEN=1`; the command for three monitors is in `monitors/DESIGN.md`. */
class DeskWindowSuite extends GlfwSuite {
  private def withDesk(body: DeskWindow => Unit): Unit = {
    assume("1".equals(System.getenv("PROSTOR_FULL_SCREEN")), "it would take the screen: PROSTOR_FULL_SCREEN=1 lets it")
    glfwDefaultWindowHints()
    val window = new GlfwWindow(glfw, "a test of Prostor", 300, 200)
    try {
      settle()
      body(new DeskWindow(window))
    } finally window.close()
  }

  private def withThree(body: DeskWindow => Unit): Unit = withDesk { on =>
    assume(on.desk.row.nonEmpty, s"no three monitors: ${on.refusal}")
    body(on)
  }

  private def settle(): Unit = for (_ <- 0 until 30) {
    glfw.poll()
    Thread.sleep(10)
  }

  private def turn(on: DeskWindow): Unit = {
    on.spread = on.next()
    settle()
  }

  /** where it is on the desktop */
  private def placeOf(window: GlfwWindow): DisplayArea = {
    val (x, y) = (Array(0), Array(0))
    glfwGetWindowPos(window.handle, x, y)
    DisplayArea(x(0), y(0), window.width, window.height)
  }

  /** of the hidden server alone: by its name, and without the stand-in of its library, which the program would take too */
  private def xrandr(options: String*): Unit = {
    val display = System.getenv("DISPLAY").nn
    assume(!display.startsWith(":0"), "this would change the desktop of the user")
    assert(Process(Seq("xrandr", "-display", display) ++ options, None, "LD_LIBRARY_PATH" -> "").! == 0)
  }

  test("F11 goes round: a window, one monitor, three, and the window where it was; twice, from each of the three monitors") {
    withThree { on =>
      val window = on.window
      val row = on.desk.row
      for (from <- row ++ row.take(1)) {
        glfwSetWindowPos(window.handle, from.x + 100, from.y + 100)
        settle()
        val before = placeOf(window)
        assert(on.desk.own.nn.name == from.name && on.spread == WindowSpread.Window && !on.isOverThree)
        turn(on)
        assert(on.spread == WindowSpread.Monitor && placeOf(window) == DisplayArea(x = from.x, y = from.y, width = from.width, height = from.height) && !on.isOverThree)
        turn(on)
        assert(on.spread == WindowSpread.Three && placeOf(window) == DisplayArea(x = row(0).x, y = row(0).y, width = 3 * from.width, height = from.height) && on.isOverThree)
        assert(on.desk.own.nn.name == row(1).name)
        turn(on)
        assert(on.spread == WindowSpread.Window && placeOf(window) == before && !on.isOverThree)
      }
    }
  }

  test("three displays are there with the window over three monitors, by a rig that nobody has told, and one when it is back") {
    withThree { on =>
      val rig = on.desk.guess
      assert(on.displays(rig).screens.size == 1)
      on.spread = WindowSpread.Three
      settle()
      val displays = on.displays(rig.copy(hiddenPixels = 50))
      assert(displays.screens.size == 3 && displays.hiddenPixels == 0 && displays.middleOf(ArraySeq(on.area)).x == on.window.width / 3)
      assert(on.displaysAt(0.9, rig).screens.size == 3)
      on.spread = WindowSpread.Monitor
      settle()
      assert(on.spread == WindowSpread.Monitor && on.window.width == on.desk.own.nn.width && on.displays(rig).screens.size == 1)
      on.spread = WindowSpread.Window
      settle()
      assert(on.displays(rig).screens.size == 1 && on.window.width == 300)
    }
  }

  test("a program that has nothing for three goes between two, and a window that is not shown yet goes over three when it is") {
    withThree { on =>
      on.spread = WindowSpread.Monitor
      settle()
      assert(on.next(takesThree = false) == WindowSpread.Window && on.next() == WindowSpread.Three)
    }
    withThree { of =>
      val hidden = new GlfwWindow(glfw, "a test of Prostor", 300, 200, isShown = false)
      try {
        val on = new DeskWindow(hidden)
        on.spread = WindowSpread.Three
        settle()
        assert(on.spread == WindowSpread.Window)
        hidden.show()
        settle()
        assert(on.spread == WindowSpread.Three && on.isOverThree)
      } finally hidden.close()
    }
  }

  test("a desk without three goes between a window and one monitor, and three that are asked for are one with a reason") {
    withDesk { on =>
      assume(on.desk.row.isEmpty)
      val before = placeOf(on.window)
      on.spread = WindowSpread.Three
      settle()
      assert(on.spread == WindowSpread.Monitor && on.refusal != null && on.window.width == on.desk.own.nn.width)
      turn(on)
      assert(on.spread == WindowSpread.Window && placeOf(on.window) == before)
    }
  }

  test("a monitor that is unplugged under the window over three leaves a plain window, a reason and no error; with it back the round is whole again") {
    withThree { on =>
      val row = on.desk.row
      val right = row(2)
      assume(right.name == "right", "the names are those of tools/hidden-display")
      val before = placeOf(on.window)
      on.spread = WindowSpread.Three
      settle()
      assert(on.spread == WindowSpread.Three)

      // GLFW asks again when an output has changed, and a new mode of it is a change
      def tellOfChange(name: String): Unit = {
        xrandr("--newmode", name, "25.2", "640", "656", "752", "800", "480", "490", "492", "525")
        xrandr("--addmode", "screen", name)
        settle()
      }

      xrandr("--delmonitor", "right")
      tellOfChange("unplugged")
      assert(glfw.monitors.size == 2 && on.spread == WindowSpread.Window && placeOf(on.window) == before)
      assert(on.refusal.nn.endsWith("there are two") && on.displays(on.desk.guess).screens.size == 1)
      glfwSetWindowPos(on.window.handle, row(1).x + 50, row(1).y + 60)
      settle()
      val onMiddle = placeOf(on.window)
      turn(on)
      assert(on.spread == WindowSpread.Monitor && on.desk.own.nn.name == "middle" && on.next() == WindowSpread.Window)

      xrandr("--delmonitor", "middle")
      tellOfChange("lonely")
      assert(on.spread == WindowSpread.Window && placeOf(on.window).width == onMiddle.width && on.refusal.nn.endsWith("there is one"))

      xrandr("--setmonitor", "middle", s"${right.width}/600x${right.height}/340+${row(1).x}+${row(1).y}", "none")
      xrandr("--setmonitor", "right", s"${right.width}/600x${right.height}/340+${right.x}+${right.y}", "none")
      tellOfChange("plugged")
      assert(on.refusal == null)
      on.spread = WindowSpread.Three
      settle()
      assert(on.spread == WindowSpread.Three && on.isOverThree)
    }
  }
}
