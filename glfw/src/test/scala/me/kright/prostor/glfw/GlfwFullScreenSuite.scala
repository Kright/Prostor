package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryUtil.NULL

import scala.collection.immutable.ArraySeq
import scala.sys.process.Process

/** Takes the whole screen, so it runs where it is asked to: `PROSTOR_FULL_SCREEN=1`, best in an Xvfb of its own, see `glfw/DESIGN.md`. */
class GlfwFullScreenSuite extends GlfwSuite {
  private def withPlainWindow(body: GlfwWindow => Unit): Unit = {
    assume("1".equals(System.getenv("PROSTOR_FULL_SCREEN")), "it would take the screen: PROSTOR_FULL_SCREEN=1 lets it")
    glfwDefaultWindowHints()
    val window = new GlfwWindow(glfw, "a test of Prostor", 80, 60)
    try {
      settle()
      body(window)
    } finally window.close()
  }

  private def settle(): Unit = for (_ <- 0 until 20) {
    glfw.poll()
    Thread.sleep(10)
  }

  private def placeOf(window: GlfwWindow): GlfwWindowPlace = {
    settle()
    GlfwWindowPlace.of(window.handle)
  }

  test("a window is full screen and goes back to where it was") {
    withPlainWindow { window =>
      val before = placeOf(window)
      window.fullScreen()
      settle()
      assert(window.isFullScreen && window.width == window.monitor.width && window.height == window.monitor.height)
      window.leaveFullScreen()
      assert(placeOf(window) == before && !window.isFullScreen)
    }
  }

  test("a window that is full screen from its show on goes back to its first size, that of the scale of the desktop") {
    assume("1".equals(System.getenv("PROSTOR_FULL_SCREEN")), "it would take the screen: PROSTOR_FULL_SCREEN=1 lets it")
    glfwDefaultWindowHints()
    val window = new GlfwWindow(glfw, "a test of Prostor", 320, 180, isShown = false)
    try {
      window.fullScreen()
      window.show()
      settle()
      assert(window.width == window.monitor.width)
      window.leaveFullScreen()
      settle()
      assert(window.width == Math.round(320 * window.scale) && window.height == Math.round(180 * window.scale))
    } finally window.close()
  }

  test("a window spans all monitors and goes back to where it was") {
    withPlainWindow { window =>
      val (before, all) = (placeOf(window), GlfwWindowPlace.over(glfw.monitors))
      window.span()
      settle()
      assert(window.isFullScreen && window.width == all.width && window.height == all.height)
      window.leaveFullScreen()
      assert(placeOf(window) == before && !window.isFullScreen)
    }
  }

  test("a window that has moved, or covers a monitor, tells to ask for its monitor again; one that stands still does not") {
    withPlainWindow { window =>
      settle()

      def isTold(change: => Unit): Boolean = {
        val before = window.placeChanges
        change
        settle()
        window.placeChanges > before
      }

      assert(!isTold(()))
      assert(isTold(glfwSetWindowPos(window.handle, 30, 20)) && isTold(glfwSetWindowSize(window.handle, 90, 70)))
      assert(isTold(window.fullScreen()) && isTold(window.leaveFullScreen()) && isTold(window.monitorsHaveChanged()))
    }
  }

  test("a window whose monitor is gone goes back to where it was at the next poll") {
    withPlainWindow { window =>
      val before = placeOf(window)
      val monitor = window.monitor
      window.fullScreen()
      settle()

      // what GLFW does to the window of a monitor that is unplugged
      glfwSetWindowMonitor(window.handle, NULL, 0, 0, monitor.width, monitor.height, 0)
      window.leaveMonitorsBut(glfw.monitors)
      assert(window.isFullScreen)
      window.leaveMonitorsBut(ArraySeq.empty)
      assert(placeOf(window) == before && !window.isFullScreen)
    }
  }

  test("a monitor that was asked before the mode of the desktop has changed is taken as it is now") {
    withPlainWindow { window =>
      assume(glfwGetPlatform() == GLFW_PLATFORM_X11, "xrandr is of X11")
      assume(glfw.monitors.size == 1, "a mode is of one output")
      val old = window.monitor
      val other = Process("xrandr").!!.linesIterator.map(_.trim).filter(_.matches("\\d+x\\d+ .*")).map(_.takeWhile(_ != ' '))
        .find(_ != s"${old.width}x${old.height}").getOrElse(cancel("the monitor has one mode"))
      Process(Seq("xrandr", "-s", other)).!
      settle()
      assert(s"${window.monitor.width}x${window.monitor.height}" == other)
      window.fullScreen(old)
      settle()
      assert(s"${window.monitor.width}x${window.monitor.height}" == other && s"${window.width}x${window.height}" == other)
      window.leaveFullScreen()
      settle()
      Process(Seq("xrandr", "-s", s"${old.width}x${old.height}")).!
      settle()
    }
  }

  test("a window opens while all monitors are off, on a desktop of any scale") {
    assume("1".equals(System.getenv("PROSTOR_FULL_SCREEN")), "it would take the screen: PROSTOR_FULL_SCREEN=1 lets it")
    glfw.poll()
    assume(glfwGetPlatform() == GLFW_PLATFORM_X11, "xrandr is of X11")
    glfwDefaultWindowHints()
    val outputs = Process(Seq("xrandr", "--listmonitors")).!!.linesIterator.drop(1).map(_.split(' ').last).toSeq
    outputs.foreach(output => Process(Seq("xrandr", "--output", output, "--off")).!)
    try {
      settle()
      assert(glfw.monitors.isEmpty)
      val window = new GlfwWindow(glfw, "a test of Prostor", 80, 60)
      try {
        info(s"${window.width}x${window.height} at a scale of ${window.scale}")
        assert(window.width >= 80 && window.height >= 60)
      } finally window.close()
    } finally {
      outputs.foreach(output => Process(Seq("xrandr", "--output", output, "--auto")).!)
      settle()
    }
  }
}
