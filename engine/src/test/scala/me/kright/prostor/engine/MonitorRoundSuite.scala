package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.glfw.{GlfwException, GlfwTestInput, GlfwTestWindow}
import me.kright.prostor.monitors.{MonitorRig, WindowSpread}
import me.kright.prostor.view.{DisplayArea, Viewpoint}
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}
import org.lwjgl.glfw.GLFW.*

import scala.util.Using

/** F11 on a desk of three monitors. Takes the whole of them, so it runs where it is asked to; the command is in `monitors/DESIGN.md`. */
class MonitorRoundSuite extends ProstorAppTests {
  private def onThree(card: VulkanPhysicalDevice, start: AppSettings = AppSettings(vsync = false))(body: ProstorApp => Unit): Unit = {
    assume("1".equals(System.getenv("PROSTOR_FULL_SCREEN")), "it would take the screen: PROSTOR_FULL_SCREEN=1 lets it")
    val made = try new ProstorApp("test", 320, 180, inspector = true, validation = VulkanValidation.Core, card = sameAs(card),
      windowHints = () => GlfwTestWindow.hint(isVisible = true), startWith = _ => start, cache = null) catch { case e: GlfwException => cancel(e) }
    Using.resource(made) { app =>
      assume(app.monitors.desk.nn.desk.row.nonEmpty, s"no three monitors: ${app.monitors.desk.nn.refusal}")
      GlfwTestInput.alone(app.window.nn)(body(app))
    }
  }

  private def look(app: ProstorApp): Viewpoint = app.look(Pga3dMotor.id, fovY = 0.8)

  private def turnUntil(app: ProstorApp, what: String, look: ProstorApp => Viewpoint = look)(isSo: => Boolean): Unit = {
    val until = System.nanoTime() + 10_000_000_000L
    while ({
      assert(app.nextFrame())
      app.draw(look(app))
      !isSo
    }) assert(System.nanoTime() < until, s"$what; the window is ${app.window.nn.width}x${app.window.nn.height}, ${app.monitors.spread}")
  }

  private def press(app: ProstorApp, keys: Int*)(look: ProstorApp => Viewpoint): Unit = {
    for (action <- Seq(GLFW_PRESS, GLFW_RELEASE)) {
      for (key <- keys) GlfwTestInput.key(app.window.nn, key, action)
      assert(app.nextFrame())
      app.draw(look(app))
    }
  }

  cardTest("F11, or Alt with Enter, goes round; a program that asks for a field of view has three displays on three monitors, panels in the middle, and its numbers when it is back") { card =>
    onThree(card) { app =>
      turnUntil(app, "it begins")(app.isWorldReady)
      val monitor = app.monitors.desk.nn.desk.own.nn
      val told = MonitorRig(width = 0.55, distance = 0.8, leftTurn = 0.5, rightTurn = 0.5)
      app.monitors.rig = told
      assert(app.monitors.refusal == null)

      for (keys <- Seq(Seq(GLFW_KEY_F11), Seq(GLFW_KEY_LEFT_ALT, GLFW_KEY_ENTER))) {
        press(app, keys*)(look)
        turnUntil(app, "one monitor")(app.width == monitor.width)
        assert(app.monitors.spread == WindowSpread.Monitor && look(app).groups.size == 1 && app.rig == told)

        press(app, keys*)(look)
        turnUntil(app, "three monitors")(app.width == 3 * monitor.width)
        assert(app.monitors.spread == WindowSpread.Three && app.settings.spread == WindowSpread.Three)
        assert(look(app).groups.map(_.x) == Seq(0, monitor.width, 2 * monitor.width) && app.rig == told)
        assert(app.middleDisplay == DisplayArea(monitor.width, 0, monitor.width, monitor.height))

        press(app, keys*)(look)
        turnUntil(app, "a window")(app.width == 320 && app.height == 180)
        assert(app.monitors.spread == WindowSpread.Window && look(app).groups.size == 1 && app.rig == told && app.settings.rigs.size == 1)
      }
    }
  }

  cardTest("a program that shows one display goes between two and says why; its picture is one") { card =>
    val camera = new OrbitCamera(OrbitView(Pga3dPoint(0, 0, 0), distance = 5))
    onThree(card) { app =>
      turnUntil(app, "it begins", _.look(camera))(app.isWorldReady)
      assert(app.monitors.refusal.nn.contains("on one monitor"))
      press(app, GLFW_KEY_F11)(_.look(camera))
      assert(app.monitors.spread == WindowSpread.Monitor)
      press(app, GLFW_KEY_F11)(_.look(camera))
      assert(app.monitors.spread == WindowSpread.Window)
    }
  }

  cardTest("a program begins as it was left: over three monitors from the settings, and goes where the settings say") { card =>
    onThree(card, AppSettings.parse("vsync = false\nspread = Three")) { app =>
      turnUntil(app, "three from the start")(app.monitors.isOverThree && look(app).groups.size == 3)
      app.settings = app.settings.copy(spread = WindowSpread.Window)
      turnUntil(app, "a window by the settings")(app.width == 320)
      app.settings = app.settings.copy(spread = WindowSpread.Monitor)
      turnUntil(app, "one monitor by the settings")(app.monitors.spread == WindowSpread.Monitor && app.width == app.monitors.desk.nn.desk.own.nn.width)
    }
  }
}
