package me.kright.prostor.glfw

import me.kright.prostor.vulkan.VulkanTestThread
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWNativeX11.glfwGetX11Window

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.sys.process.Process

class GlfwWindowSuite extends GlfwSuite {
  private def monitor(x: Int, y: Int, width: Int, height: Int) =
    GlfwMonitor(handle = x + 1, "test", x, y, width, height, refreshHz = 60, widthM = 0.5, heightM = 0.3, scale = 1.0)

  test("the size follows the window, in pixels") {
    val window = new GlfwTestWindow(glfw, 80, 60, isVisible = false)
    try {
      assert((window.width, window.height) == (80, 60) && window.glfwWindow.scale > 0 && !window.glfwWindow.isFocused)
      window.resize(120, 50)
      assert((window.width, window.height) == (120, 50))
    } finally window.close()
  }

  test("a window put away tells it, though it keeps its size on X11") {
    val window = new GlfwTestWindow(glfw, 80, 60, isVisible = true)
    try {
      glfw.poll()
      assume(glfwGetPlatform() == GLFW_PLATFORM_X11, "not X11")
      assert(!window.glfwWindow.isMinimized)
      glfwIconifyWindow(window.glfwWindow.handle)
      val until = System.nanoTime() + 2_000_000_000L
      while (!window.glfwWindow.isMinimized && System.nanoTime() < until) {
        Thread.sleep(5)
        glfw.poll()
      }
      assert(window.glfwWindow.isMinimized && window.width == 80)
    } finally window.close()
  }

  test("a window that waits for its show is not on the desktop, nor when full screen is asked for and taken back meanwhile") {
    GlfwTestWindow.hint(isVisible = true)
    val window = new GlfwWindow(glfw, "a test of Prostor", 80, 60, isShown = false)
    try {
      val first = window.width
      def isOnDesktop: Boolean = glfwGetWindowAttrib(window.handle, GLFW_VISIBLE) == GLFW_TRUE

      window.fullScreen()
      window.leaveFullScreen()
      window.span()
      assert(window.isHidden && !isOnDesktop && !window.isFullScreen && window.width == first)
      window.leaveFullScreen()
      window.show()
      assert(!window.isHidden && isOnDesktop && !window.isFullScreen)
    } finally window.close()
  }

  test("a window grows by the scale in its shape, no larger than there is room, and moves only as far as it would look out") {
    val room = GlfwWindowPlace(13, 58, width = 3814, height = 1993, isDecorated = false)
    val asked = GlfwWindowPlace(209, 266, width = 1600, height = 900, isDecorated = true)
    assert(asked.grown(1, room) == asked)
    assert(asked.grown(1.25, room) == asked.copy(width = 2000, height = 1125))
    assert(asked.grown(2, room) == asked.copy(y = 251, width = 3200, height = 1800))
    assert(asked.grown(3, room) == asked.copy(y = 58, width = 3543, height = 1993))
    assert(asked.copy(width = 7628, height = 1000).grown(2, room) == asked.copy(x = 13, width = 3814, height = 500))
  }

  test("a window opens as many times larger as the scale of the desktop, within the work area and once, whatever GLFW is told") {
    for (isShown <- Seq(false, true); isGrownByGlfw <- Seq(false, true)) {
      GlfwTestWindow.hint(isVisible = true)
      glfwWindowHint(GLFW_SCALE_TO_MONITOR, if (isGrownByGlfw) GLFW_TRUE else GLFW_FALSE)
      def withFirst(width: Int, height: Int)(body: GlfwWindow => Unit): Unit = {
        val window = new GlfwWindow(glfw, "a test of Prostor", width, height, isShown)
        try body(window) finally window.close()
      }

      withFirst(160, 90) { window =>
        info(s"${window.width}x${window.height} at a scale of ${window.scale}")
        assert(window.width == Math.round(160 * window.scale) && window.height == Math.round(90 * window.scale))
      }
      withFirst(4000, 3000) { window =>
        val room = GlfwWindowPlace.roomOn(window.monitor, window.handle)
        if (window.scale > 1 && glfwGetPlatform() != GLFW_PLATFORM_WAYLAND) {
          assert(window.width <= room.width && window.height <= room.height && (window.width == room.width || window.height == room.height))
          assert(Math.abs(window.width * 3 - window.height * 4) <= 4)
        }
      }
    }
  }

  test("monitors go from left to right") {
    val monitors = glfw.monitors
    if (monitors.isEmpty) cancel("no monitor")
    info(monitors.mkString("; "))
    assert(monitors.map(_.x) == monitors.map(_.x).sorted)
    assert(monitors.forall(monitor => monitor.width > 0 && monitor.height > 0 && monitor.refreshHz >= 0 && monitor.scale > 0))
    withWindow(window => assert(monitors.contains(window.monitor) && !window.isFullScreen))
  }

  test("a window is on the monitor that shows the most of it, and over all it is as large as they are together") {
    val monitors = ArraySeq(monitor(0, 0, 100, 80), monitor(100, -20, 200, 120), monitor(300, 0, 100, 80))
    def mostOf(x: Int, y: Int): GlfwMonitor = monitors.maxBy(GlfwWindowPlace(x, y, width = 60, height = 40, isDecorated = true).areaOn)
    assert(mostOf(10, 10) == monitors(0) && mostOf(65, 10) == monitors(0) && mostOf(75, 10) == monitors(1) && mostOf(280, 10) == monitors(2))
    assert(GlfwWindowPlace(1000, 1000, 10, 10, isDecorated = true).areaOn(monitors(0)) == 0)
    assert(GlfwWindowPlace.over(monitors) == GlfwWindowPlace(0, -20, 400, 120, isDecorated = false))
  }

  test("a place no monitor shows any more is moved to the middle of the first one, and made no larger than it") {
    val monitors = ArraySeq(monitor(-100, 0, 100, 80), monitor(0, 0, 200, 120))
    val seen = GlfwWindowPlace(190, 110, width = 60, height = 40, isDecorated = true)
    assert(seen.shownOn(monitors) == seen && seen.shownOn(ArraySeq.empty) == seen)
    assert(seen.copy(x = 200).shownOn(monitors) == seen.copy(x = -80, y = 20))
    assert(GlfwWindowPlace(-32000, -32000, 300, 40, isDecorated = false).shownOn(monitors) == GlfwWindowPlace(-100, 20, 100, 40, isDecorated = false))
  }

  test("a monitor that is gone is refused by name, and the window stays as it was") {
    val gone = monitor(0, 0, 80, 60)
    withWindow { window =>
      val before = GlfwWindowPlace.of(window.handle)
      val why = "the window \"a test of Prostor\": the monitor \"test\" is gone, `glfw.monitors` are those there are"
      assert(intercept[GlfwException](window.fullScreen(gone)).getMessage == why)
      if (glfwGetPlatform() != GLFW_PLATFORM_WAYLAND) assert(intercept[GlfwException](window.span(ArraySeq(gone))).getMessage == why)
      assert(!window.isFullScreen && GlfwWindowPlace.of(window.handle) == before)
    }
  }

  test("a closed window is refused by name in all it can do, and is closed twice") {
    var closed: GlfwWindow | Null = null
    withWindow(closed = _)
    val window = closed.nn
    window.close()
    val uses = Seq(() => window.fullScreen(monitor(0, 0, 80, 60)), () => window.span(), () => window.leaveFullScreen(), () => window.monitor,
      () => window.mouse.isCaptured = true)
    for (use <- uses) assert(intercept[IllegalStateException](use()).getMessage == "the window \"a test of Prostor\" is closed")
  }

  test("Xinerama knows the monitors of GLFW, at the same places") {
    glfw.poll()
    assume(glfwGetPlatform() == GLFW_PLATFORM_X11, "not X11")
    val screens = new X11Library().screens()
    assume(screens.nonEmpty, "Xinerama is off")
    assert(screens.map(screen => (screen.x, screen.y, screen.width, screen.height)).toSet ==
      glfw.monitors.map(monitor => (monitor.x, monitor.y, monitor.width, monitor.height)).toSet)
    assert(screens.map(_.number) == screens.indices)
  }

  test("a window over several monitors asks the compositor to let it past, until it is closed") {
    glfw.poll()
    assume(glfwGetPlatform() == GLFW_PLATFORM_X11, "not X11")
    assume(Files.isExecutable(Path.of("/usr/bin/xprop")), "no xprop to look with")
    withWindow { window =>
      def asked: String = Process(Seq("xprop", "-id", glfwGetX11Window(window.handle).toString, "_NET_WM_BYPASS_COMPOSITOR")).!!.trim
      val span = new X11Span(window.handle, GlfwWindowPlace.of(window.handle))
      glfw.poll()
      assert(asked == "_NET_WM_BYPASS_COMPOSITOR(CARDINAL) = 1")
      span.close()
      glfw.poll()
      assert(asked == "_NET_WM_BYPASS_COMPOSITOR:  not found.")
    }
  }

  test("a second GLFW, one closed before its window and one called from another thread are refused by name") {
    assert(intercept[IllegalStateException](new Glfw).getMessage == "GLFW is started already: one Glfw serves all windows")
    withWindow { window =>
      assert(intercept[IllegalStateException](glfw.close()).getMessage == "GLFW is closed before its window \"a test of Prostor\"")
      new VulkanTestThread("another")({
        for (use <- Seq(() => window.fullScreen(), () => new GlfwControllers(glfw).read())) {
          assert(intercept[IllegalStateException](use()).getMessage.contains("and is called from"))
        }
      }).join()
    }
  }

  test("a window GLFW does not make is told with the reason of GLFW") {
    val refused = intercept[GlfwException](new GlfwWindow(glfw, "none", 0, 0))
    assert(refused.getMessage.startsWith("no window \"none\" of 0x0: "))
  }
}
