package me.kright.prostor.engine

import imgui.ImGui
import imgui.`type`.ImString
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{Displays, Viewpoint}
import me.kright.prostor.glfw.{GlfwTestInput, GlfwWindow}
import me.kright.prostor.model.{LinearColor, Placement}
import me.kright.prostor.monitors.{MonitorCount, MonitorRig}
import me.kright.prostor.tone.Screen
import me.kright.prostor.vulkan.*
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_FIFO_KHR

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** programs with windows: small, on the desktop for a moment */
class ProstorAppWindowSuite extends ProstorAppTests, AppWindowTests {
  private def viewpointOf(app: ProstorApp): Viewpoint =
    app.look(Pga3dMotor.id, Displays.row(app.windows.size, width = 1, height = 1, distance = 1))

  /** turns until `isDone`; how many times the body of `draw` was called */
  private def turnUntil(app: ProstorApp)(isDone: => Boolean): Int = {
    val until = System.nanoTime() + ProstorAppWindowSuite.patienceNs
    var drawn = 0
    while (!isDone) {
      assert(System.nanoTime() < until, "it takes too long")
      assert(app.nextFrame())
      app.draw(viewpointOf(app))(_ => drawn += 1)
    }
    drawn
  }

  private def turns(app: ProstorApp, count: Int): Int = {
    val last = app.frameNumber + count
    turnUntil(app)(app.frameNumber >= last)
  }

  private def sizeHeard(window: GlfwWindow, width: Int, height: Int): Unit = {
    val callback = glfwSetFramebufferSizeCallback(window.handle, null).nn
    glfwSetFramebufferSizeCallback(window.handle, callback)
    callback.invoke(window.handle, width, height)
  }

  private def iconifyHeard(window: GlfwWindow, isIconified: Boolean): Unit = {
    val callback = glfwSetWindowIconifyCallback(window.handle, null).nn
    glfwSetWindowIconifyCallback(window.handle, callback)
    callback.invoke(window.handle, isIconified)
  }

  cardTest("a window is drawn into, resized and closed by the user: the picture follows its size, the loop ends") { card =>
    Using.resource(windowApp(card)) { app =>
      val window = app.window.nn
      val surface = app.windows(0).surface.nn
      app.settings = app.settings.copy(vsync = true)
      assert(turns(app, 3) > 0 && surface.swapchain.nn.mode == VK_PRESENT_MODE_FIFO_KHR)
      app.settings = app.settings.copy(vsync = false)
      assert(turns(app, 5) > 0 && surface.swapchain.nn.mode == surface.surface.nn.unsyncedMode && app.dt > 0 && app.dt <= 0.1 && app.time > 0)
      glfwSetWindowSize(window.handle, 120, 80)
      assert(turnUntil(app)(app.width == 120 && app.height == 80) >= 0)
      assert(turns(app, 3) > 0 && window.width == 120 && app.canvas.shown(0).info.height == 80)
      glfwSetWindowShouldClose(window.handle, true)
      assert(!app.nextFrame() && app.frameNumber > 8)
    }
  }

  cardTest("a game that holds the mouse has it again when the panels are closed; a click on a panel is none of the game's") { card =>
    Using.resource(windowApp(card, inspector = true)) { app =>
      val window = app.window.nn
      val inspector = app.inspecting.nn
      val camera = new FlyingCamera(Pga3dPoint(0, 0, 0), holdsMouse = true)
      def turn(count: Int = 1): Unit = for (_ <- 0 until count) {
        assert(app.nextFrame())
        app.input.isFocused = true
        camera.turn(app.input)
        app.draw(viewpointOf(app))(_ => ())
      }

      glfwSetWindowSize(window.handle, 640, 480)
      turnUntil(app)(app.width == 640)
      GlfwTestInput.alone(window) {
        GlfwTestInput.enter(window, isInside = true)
        turn(3)
        assert(window.mouse.isCaptured)
        inspector.show(AppPanel.Memory)
        turn(3)
        assert(!window.mouse.isCaptured)

        val yaw = camera.yaw
        // Memory lies there; the last place is beside it
        for ((x, y, isTaken) <- Seq((300.0, 60.0, true), (30.0, 400.0, false))) {
          GlfwTestInput.enter(window, isInside = true)
          GlfwTestInput.move(window, x, y)
          turn(2)
          GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
          turn()
          assert(app.input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT) != isTaken)
          GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
          turn(2)
        }
        assert(camera.yaw == yaw && !window.mouse.isCaptured)
        inspector.show(AppPanel.Memory, isShown = false)
        GlfwTestInput.enter(window, isInside = true)
        turn(3)
        assert(window.mouse.isCaptured)

        GlfwTestInput.key(window, GLFW_KEY_ESCAPE, GLFW_PRESS)
        turn(3)
        assert(!window.mouse.isCaptured && glfwGetInputMode(window.handle, GLFW_CURSOR) == GLFW_CURSOR_NORMAL)
        GlfwTestInput.enter(window, isInside = true)
        GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        turn(3)
        assert(window.mouse.isCaptured && !app.input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT))
      }
    }
  }

  cardTest("a limit of frames holds the loop of a window back from the next frame on, and lets it go; with a variable rate the time is as it has passed") { card =>
    Using.resource(windowApp(card)) { app =>
      turns(app, 3)
      app.settings = app.settings.copy(rateLimit = 25, variableRate = true)
      turns(app, 2)
      val (time, begun) = (app.time, System.nanoTime())
      val held = for (_ <- 0 until 10) yield {
        turns(app, 1)
        app.dt
      }
      val passed = (System.nanoTime() - begun) / 1e9
      // the median: a thread that is held up between the limit and the clock makes one frame longer and the next as much shorter
      assert(passed > 9 * 0.04 && held.sorted.apply(5) >= 0.0399 && Math.abs(app.time - time - passed) < 0.1)
      val times = for (i <- 0 until 22) yield {
        if (i % 2 == 1) Thread.sleep(48)
        turns(app, 1)
        app.dt
      }
      // medians, and no upper bound: work comes on top of the sleep, more of it on a busy machine
      val Seq(short, long) = Seq(0, 1).map(parity => times.indices.filter(_ % 2 == parity).map(times).sorted.apply(5)): @unchecked
      assert(long - short > 0.004, "a frame of 40 ms and one of 48 are not taken for two of 44")
      app.settings = app.settings.copy(rateLimit = 0, variableRate = false)
      turns(app, 2)
      val free = System.nanoTime()
      turns(app, 10)
      assert((System.nanoTime() - free) / 1e9 < passed)
      assert(app.windows(0).refreshHz == app.windows(0).window.nn.monitor.refreshHz)
    }
  }

  cardTest("a window that is not full screen hides no pixels, whatever is told of the driver") { card =>
    Using.resource(windowApp(card)) { app =>
      turns(app, 1)
      val groups = app.look(Pga3dMotor.id, MonitorRig(MonitorCount.Three, hiddenPixels = 6)).groups
      assert(groups.map(group => (group.x, group.width)) == Seq((0, 32), (32, 32), (64, 32)))
    }
  }

  cardTest("a window asked for HDR is drawn for what it has: for HDR, or for sRGB with the reason told, and back") { card =>
    Using.resource(windowApp(card)) { app =>
      val window = app.windows(0)
      turns(app, 2)
      val hdr = Screen(VulkanSignal.Hdr10, peak = 1000, gamma = 1.1)
      assert(window.display.startsWith(window.window.nn.monitor.name) && window.display.endsWith(" mm"))
      setScreen(app, hdr)
      assert(turns(app, 3) > 0)
      if (window.surface.nn.offered.contains(VulkanSignal.Hdr10)) assert(window.refusal == null && window.shownOn == hdr)
      else {
        assert(window.refusal.nn.contains("no Hdr10 in this window"))
        assert(window.shownOn == Screen(gamma = 1.1) && !app.isChanging && app.settings.screen(window.display) == hdr)
      }
      assert(app.canvas.shown(0).info.format == window.shownOn.signal.format)
      setScreen(app, Screen.neutral)
      assert(turns(app, 3) > 0 && window.refusal == null && window.shownOn == Screen.neutral)
    }
  }

  cardTest("a minimized window, on X11 and on Windows: no pass is recorded, uploads travel, the program goes on 60 times a second, and it comes back") { card =>
    Using.resource(windowApp(card)) { app =>
      import app.given
      val window = app.window.nn
      val target = app.scope(new VulkanBuffer[Float]("test/uploaded", 4))
      def hides(asHidden: => Unit, asSeen: => Unit): Unit = {
        assert(turns(app, 2) > 0)
        asHidden
        val timeBefore = app.time
        val began = System.nanoTime()
        val ticket = app.device.uploads.write(target.all)(i => i.toFloat)
        assert(turns(app, 20) == 0)
        val seconds = (System.nanoTime() - began) * 1e-9
        assert(seconds > 0.25 && seconds < 2 && app.time - timeBefore > 0.2, s"$seconds s, ${app.time - timeBefore} s")
        assert(app.width == 96 && ticket.isDone)
        asSeen
        assert(turns(app, 5) > 0)
      }

      hides(iconifyHeard(window, isIconified = true), iconifyHeard(window, isIconified = false))
      hides(sizeHeard(window, 0, 0), sizeHeard(window, 96, 64))
    }
  }

  cardTest("a scene in a window: a model is loaded while frames go on, and one that comes while the window is minimized is seen after it") { card =>
    val file = TestCarFile.write(Path.of("target", "models", "window.gltf"))
    Using.resource(windowApp(card)) { app =>
      val window = app.window.nn
      val first = app.load(file)
      app.scene.move(first.root, Placement.at(0, -0.75, 6).pose)
      turnUntil(app)(first.isLoaded && app.isWorldReady)
      assert(turns(app, 1) > 0 && app.pixel(48, 32).radiance.r > 3 * app.pixel(48, 32).radiance.b)

      iconifyHeard(window, isIconified = true)
      val second = app.load(file)
      app.scene.move(second.root, Placement.at(0, -0.75, 3).pose)
      assert(turnUntil(app)(second.isLoaded) == 0 && turns(app, 3) == 0)
      app.scene.change(second.model.nn.material("paint"), second.model.nn.material("paint").value.copy(baseColor = LinearColor(0.02, 0.02, 0.8)))
      iconifyHeard(window, isIconified = false)
      assert(turnUntil(app)(app.pixel(48, 32).radiance.b > 3 * app.pixel(48, 32).radiance.r) > 0)
    }
  }

  cardTest("two windows: each shows its display, the mouse is told in the picture of both, the second is taken away") { card =>
    Using.resource(windowApp(card)) { app =>
      val second = addWindow(app, 80, 40).window.nn
      assert(turns(app, 3) > 0 && app.width == 176 && app.windows.size == 2)
      GlfwTestInput.enter(app.window.nn, isInside = false)
      GlfwTestInput.enter(second, isInside = true)
      GlfwTestInput.move(second, 10, 20)
      GlfwTestInput.key(second, GLFW_KEY_W, GLFW_PRESS)
      val input = new FrameInput
      input.read(ArraySeq(app.window.nn, second))
      assert(input.x == 96 + 10 && input.y == 20 && input.isDown(GLFW_KEY_W) && input.wasPressed(GLFW_KEY_W))
      app.removeWindow(app.windows(1))
      assert(turns(app, 3) > 0 && app.width == 96 && app.windows.size == 1)
      assert(intercept[IllegalArgumentException](app.removeWindow(app.windows(0))).getMessage.nn.contains("only a window that was added"))
    }
  }

  cardTest("the first window is asked to close: the program sees it for a turn and says no, or the loop ends") { card =>
    Using.resource(windowApp(card)) { app =>
      val window = app.windows(0)
      assert(turns(app, 2) > 0 && !window.isCloseAsked)
      glfwSetWindowShouldClose(app.window.nn.handle, true)
      assert(window.isCloseAsked)
      window.keepOpen()
      assert(!window.isCloseAsked && turns(app, 2) > 0)
      glfwSetWindowShouldClose(app.window.nn.handle, true)
      assert(!app.nextFrame() && !app.nextFrame())
      window.keepOpen()
      assert(turns(app, 2) > 0, "asked after the loop, and it goes on")
    }
  }

  cardTest("three displays, a window for each, and the middle one is closed by its cross: it is hidden, the loop and its displays go on") { card =>
    Using.resource(windowApp(card)) { app =>
      val middle = addWindow(app, 80, 40)
      addWindow(app, 60, 50)
      assert(turns(app, 3) > 0)
      glfwSetWindowShouldClose(middle.window.nn.handle, true)
      assert(turns(app, 3) > 0 && app.windows.size == 3 && app.width == 236)
      assert(middle.window.nn.isHidden && !middle.isCloseAsked && !middle.acquire(app.settings, timeoutNs = 0))
      assert(glfwGetWindowAttrib(middle.window.nn.handle, GLFW_VISIBLE) == GLFW_FALSE)
      middle.window.nn.show()
      assert(turnUntil(app)(middle.surface.nn.image != null || app.frameNumber > 200) >= 0 && !middle.window.nn.isHidden)
      app.removeWindow(middle)
      assert(turns(app, 3) > 0 && app.width == 156)
    }
  }

  cardTest("what is the program's is closed first, before a window that was added after it") { card =>
    var wasOpen = false
    Using.resource(windowApp(card)) { app =>
      val ofProgram: AutoCloseable = () => wasOpen = app.windows.forall(_.surface.nn.acquire(vsync = false))
      app.scope(ofProgram)
      addWindow(app, 40, 30)
      turns(app, 1)
    }
    assert(wasOpen)
  }

  cardTest("a click and a key that a panel takes are not in the input of the program; those beside it are") { card =>
    Using.resource(windowApp(card, panels = true)) { app =>
      val window = app.window.nn
      val text = new ImString("", 20)

      def isDownAt(x: Double): (Boolean, Boolean) = {
        GlfwTestInput.enter(window, isInside = true)
        GlfwTestInput.move(window, x, 20)
        for (turn <- 0 until 6) {
          if (turn == 3) GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
          assert(app.nextFrame())
          ImGui.setNextWindowPos(0f, 0f)
          ImGui.setNextWindowSize(50f, 64f)
          ImGui.begin("panel")
          ImGui.setCursorPos(0f, 0f)
          ImGui.inputTextMultiline("##text", text, 50f, 64f)
          ImGui.end()
          app.draw(viewpointOf(app))(_ => ())
        }
        val areDown = (app.input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT), app.input.isDown(GLFW_KEY_W))
        GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        areDown
      }

      GlfwTestInput.alone(window) {
        GlfwTestInput.key(window, GLFW_KEY_W, GLFW_PRESS)
        assert(isDownAt(x = 20) == (false, false))
        assert(isDownAt(x = 80) == (true, true))
      }
    }
  }

  cardTest("an exception in a turn closes the windows and all else, and leaves by itself") { card =>
    for (isInPasses <- Seq(false, true)) {
      // not by `intercept`: it would take a test cancelled for want of a display for a failed one
      val thrown = try {
        Using.resource(windowApp(card, panels = true)) { app =>
          addWindow(app, 40, 30)
          turns(app, 2)
          assert(app.nextFrame())
          ImGui.begin("panel")
          if (!isInPasses) throw new Broken
          ImGui.end()
          app.draw(viewpointOf(app))(_ => throw new Broken)
          turns(app, 1000)
        }
        fail("nothing was thrown")
      } catch { case broken: Broken => broken }
      assert(thrown.getSuppressed.nn.isEmpty, thrown.getSuppressed.nn.mkString("; "))
    }
  }
}


private final class Broken extends RuntimeException("broken on purpose")


private object ProstorAppWindowSuite {
  private val patienceNs = 40_000_000_000L
}
