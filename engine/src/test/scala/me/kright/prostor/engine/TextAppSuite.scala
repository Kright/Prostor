package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.view.{Displays, Dot, LineColor, TestDots}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.tone.Screen
import me.kright.prostor.text.TextAlign
import me.kright.prostor.vulkan.{VulkanSignal, VulkanTestPixels, VulkanValidation}

import java.nio.file.Path
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** lines of text over the picture of an app */
class TextAppSuite extends ProstorAppTests {
  private def columnsOf(pixels: VulkanTestPixels): Seq[Int] = pixels.all.filter((x, y) => pixels.rgba(x, y)(0) > 40).map(_.x).toSeq.distinct.sorted

  private def turn(app: ProstorApp, displays: Displays | Null = null)(lines: => Unit): Unit = {
    assert(app.nextFrame())
    lines
    app.draw(if (displays == null) app.look(Pga3dMotor.id) else app.look(Pga3dMotor.id, displays))(_ => ())
  }

  cardTest("a line is seen in the frame it was asked for in, in its png too, and not in the next") { card =>
    Using.resource(headlessApp(card, frames = 2, width = 320, height = 180)) { app =>
      turn(app)(app.text.line("3 of 10", y = 0.1, size = 0.1))
      val shown = shownBy(app)
      val columns = columnsOf(shown)
      assert(columns.nonEmpty && Math.abs(columns.head + columns.last - 319) <= 2 && !shown.all.exists((x, y) => y > 40 && shown.rgba(x, y)(0) > 40))
      val file = Path.of("target", "pictures", "text of an app.png")
      app.savePng(file)
      val png = ImageIO.read(file.toFile).nn
      assert(shown.all.forall((x, y) => (png.getRGB(x, y) >> 16 & 255) == shown.rgba(x, y)(0)))
      turn(app)(())
      assert(columnsOf(shownBy(app)).isEmpty)
    }
  }

  cardTest("on three displays of one window a line is on the middle one, or on the one it names, and none is where the frame hides the picture") { card =>
    Using.resource(headlessApp(card, frames = 4, width = 660, height = 120)) { app =>
      val displays = Displays.row(3, width = 0.6, height = 0.34, distance = 0.7, turn = 1).copy(hiddenPixels = 30)
      val long = "a line that is longer than its display " * 2
      for ((display, from) <- Seq(-1 -> 230, 0 -> 0, 1 -> 230, 2 -> 460)) {
        turn(app, displays)(app.text.line(long, size = 0.2, display = display))
        val columns = columnsOf(shownBy(app))
        assert(columns.head >= from && columns.last < from + 200 && columns.last - columns.head > 180)
      }
    }
  }

  cardTest("of three windows each has the lines of its own display, and white is the paper of its screen; the png of each has them too") { card =>
    Using.resource(headlessApp(card, frames = 2)) { app =>
      app.addWindow(160, 90)
      app.addWindow(160, 90)
      setScreen(app, Screen(VulkanSignal.Hdr10, white = 200, peak = 1000), window = 2)
      val displays = Displays.row(3, width = 0.6, height = 0.34, distance = 0.7, turn = 1)
      turn(app, displays) {
        app.text.line("middle", size = 0.3)
        app.text.line("right", size = 0.3, display = 2)
      }
      assert(columnsOf(shownBy(app, 0)).isEmpty && columnsOf(shownBy(app, 1)).nonEmpty)
      val lit = for (window <- 0 until 3) yield {
        val file = Path.of("target", "pictures", s"text of window $window.png")
        app.savePng(file, window)
        val png = ImageIO.read(file.toFile).nn
        (for (x <- 0 until 160; y <- 0 until 90) yield png.getRGB(x, y) & 255).max
      }
      assert(lit(0) == 0 && lit(1) > 200 && lit(2) > 200)
    }
  }

  cardTest("panels lie over the text") { card =>
    Using.resource(headlessApp(card, frames = 6, width = 320, height = 180, panels = true)) { app =>
      def seen(hasPanel: Boolean): VulkanTestPixels = {
        for (_ <- 0 until 3) turn(app) {
          app.text.line("■", size = 0.4, color = LineColor(1, 0, 0))
          if (hasPanel) {
            ImGui.setNextWindowPos(100, 40)
            ImGui.setNextWindowSize(120, 100)
            ImGui.setNextWindowBgAlpha(1)
            ImGui.begin("over")
            ImGui.end()
          }
        }
        shownBy(app)
      }

      assert(seen(hasPanel = false).rgba(160, 90)(0) == 255 && seen(hasPanel = true).rgba(160, 90)(0) < 100)
    }
  }

  cardTest("letters are made beside the loop: until then a frame goes on without them") { card =>
    val executor = new HeldExecutor
    val run = new HeadlessRun(Int.MaxValue, loadsAtOnce = false)
    Using.resource(headlessApp(card, run = run, executor = executor)) { app =>
      turn(app)(app.text.line("wait", size = 0.3))
      assert(!app.text.isReady && columnsOf(shownBy(app)).isEmpty)
      executor.runAll()
      turn(app)(app.text.line("wait", size = 0.3))
      assert(app.text.isReady && columnsOf(shownBy(app)).nonEmpty)
    }
  }

  cardTest("a point of the world is on the display and at the place where it is drawn, with a border too") { card =>
    val displays = Displays.row(3, width = 0.6, height = 0.6, distance = 0.7, turn = 1)
    for (border <- Seq(0, 32)) Using.resource(headlessApp(card, frames = 9, width = 480, height = 160, start = AppSettings(border = border))) { app =>
      val dots = app.scope(new TestDots(app.glsl)(using app.device))
      for ((point, display) <- Seq(Pga3dPoint(0.4, 0.3, 5) -> 1, Pga3dPoint(5, -0.4, 3) -> 0, Pga3dPoint(-5, 0.5, 2.5) -> 2)) {
        assert(app.nextFrame())
        val viewpoint = app.look(Pga3dMotor.id, displays)
        app.draw(viewpoint)(dots.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(Dot(point, radius = 3, Dot.gray(1e6)))))
        val pixels = shownBy(app)
        val lit = pixels.all.filter((x, y) => pixels.rgba(x, y)(0) > 40).toSeq
        val place = app.onDisplay(viewpoint, point).nn
        assert(place.display == display && place.isShown)
        assert(Math.abs(lit.map(_.x).sum.toDouble / lit.size + 0.5 - 160 * (display + place.x)) < 1 && Math.abs(lit.map(_.y).sum.toDouble / lit.size + 0.5 - 160 * place.y) < 1)
      }
      assert(app.onDisplay(app.look(Pga3dMotor.id, displays), Pga3dPoint(0, 0, -5)) == null)
    }
  }

  cardTest("what a line cannot be is told by the app, with its title") { card =>
    val told = ArrayBuffer[String]()
    Using.resource(new ProstorApp("Lanterns", 160, 90, new HeadlessRun(1), validation = VulkanValidation.Core, card = sameAs(card), tell = told += _)) { app =>
      turn(app)(app.text.line("wide " * 20, align = TextAlign.Left))
      assert(told.count(line => line.startsWith("Lanterns: text `wide") && line.contains("smaller")) == 1)
    }
  }
}
