package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.tone.Screen
import me.kright.prostor.view.{Displays, Dot, SeenPixel, TestDots}
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanSignal, VulkanValidation}
import org.lwjgl.glfw.GLFW.*

import java.lang.foreign.ValueLayout
import java.nio.file.{Files, Path}
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** the picture of a window in the memory of the program */
class ShownPixelsSuite extends ProstorAppTests {
  private val dots = ArraySeq(
    Dot(Pga3dPoint(-0.5, 0, 5), radius = 20, Dot.gray(3e3)),
    Dot(Pga3dPoint(0.5, 0.2, 5), radius = 20, Dot.gray(3e5)))

  private def bytesOf(app: ProstorApp, window: Int = 0, hasOverlay: Boolean = true, isOfWindow: Boolean = true): Seq[Byte] =
    Using.resource(app.shownPixels(window, hasOverlay)) { shown =>
      if (isOfWindow) assert(shown.width == app.windows(window).width && shown.height == app.windows(window).height)
      shown.await().toArray(ValueLayout.JAVA_BYTE).toSeq
    }

  /** alpha means nothing */
  private def colors(bytes: Seq[Byte]): Seq[Byte] = bytes.indices.filter(_ % 4 != 3).map(bytes)

  /** three turns with the dots, then what is asked of the last */
  private def after[T](card: VulkanPhysicalDevice, screen: Screen, isOverlaid: Boolean, isEye: Boolean = false)(ask: ProstorApp => T): T =
    Using.resource(headlessApp(card, frames = 4, panels = isOverlaid)) { app =>
      import app.given
      setScreen(app, screen)
      if (isEye) new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))
      if (isOverlaid) app.text
      for (_ <- 0 until 3) {
        assert(app.nextFrame())
        if (isOverlaid) {
          app.text.line("3 of 10", y = 0.6, size = 0.2)
          ImGui.setNextWindowPos(0f, 0f)
          if (ImGui.begin("panel")) ImGui.text("paper")
          ImGui.end()
        }
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
      }
      ask(app)
    }

  cardTest("the pixels are those of the window, red first from the top, and of the file") { card =>
    after(card, Screen.neutral, isOverlaid = true) { app =>
      val bytes = bytesOf(app)
      assert(bytes == shownBy(app).bytes.toSeq)
      val file = Path.of("target", "pictures", "shown pixels.png")
      app.savePng(file)
      val saved = ImageIO.read(file.toFile).nn
      for (y <- 0 until 90; x <- 0 until 160) {
        val at = 4 * (y * 160 + x)
        assert((saved.getRGB(x, y) & 0xffffff) == ((bytes(at) & 255) << 16 | (bytes(at + 1) & 255) << 8 | (bytes(at + 2) & 255)))
      }
    }
  }

  cardTest("without the overlay they are those of a program that has none, corrections of the screen and glare too, and the next frame is as it would be") { card =>
    for (screen <- ArraySeq(Screen.neutral, Screen(gamma = 1.3, red = 0.8)); isEye <- ArraySeq(false, true)) {
      val alone = after(card, screen, isOverlaid = false, isEye)(app => colors(bytesOf(app)))
      after(card, screen, isOverlaid = true, isEye) { app =>
        val whole = bytesOf(app)
        assert(colors(bytesOf(app, hasOverlay = false)) == alone && colors(whole) != alone)
        assert(bytesOf(app) == whole)
      }
    }
  }

  cardTest("a window of HDR gives sRGB, with the overlay and without, and so does its file") { card =>
    val hdr = Screen(VulkanSignal.Hdr10, white = 200, peak = 1000)
    def pictures(screen: Screen): Seq[Seq[Byte]] = after(card, screen, isOverlaid = true) { app =>
      val file = Path.of("target", "pictures", "shown pixels without.png")
      app.savePng(file, hasOverlay = false)
      Seq(colors(bytesOf(app)), colors(bytesOf(app, hasOverlay = false)), Files.readAllBytes(file).toSeq)
    }
    assert(pictures(hdr) == pictures(Screen.neutral))
  }

  cardTest("nobody waits for them: they are ready some turns later, and are still those of their frame") { card =>
    Using.resource(headlessApp(card, frames = 1000)) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))
      def turn(dots: ArraySeq[Dot]): Unit = {
        assert(app.nextFrame())
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
      }

      turn(dots)
      val before = bytesOf(app)
      Using.resource(app.shownPixels()) { shown =>
        turn(dots.take(1))
        while (shown.ready == null) turn(dots.take(1))
        assert(shown.ready.nn.toArray(ValueLayout.JAVA_BYTE).toSeq == before && bytesOf(app) != before)
      }
    }
  }

  cardTest("of two windows each gives its own; before the first draw there is nothing to give, nor of a window that was added since") { card =>
    Using.resource(headlessApp(card, frames = 3)) { app =>
      app.addWindow(100, 60)
      val refused = intercept[IllegalStateException](app.shownPixels())
      assert(refused.getMessage == "test: a picture is asked for before the first draw, there is none yet")
      showDots(app, dots.take(1), Displays.row(2, width = 1, height = 0.6, distance = 1))
      assert(bytesOf(app).size == 4 * 160 * 90 && bytesOf(app, window = 1).size == 4 * 100 * 60)
      app.addWindow(50, 40)
      assert(intercept[IllegalStateException](app.shownPixels(window = 2)).getMessage == "test: window 2 has no picture yet, nothing is drawn since it was added")
      assert(bytesOf(app).size == 4 * 160 * 90)
    }
  }

  cardTest("while the shaders of the world are made it is black without the panels, on a screen of HDR too") { card =>
    for (screen <- ArraySeq(Screen.neutral, Screen(VulkanSignal.Hdr10, white = 200, peak = 1000))) {
      Using.resource(new ProstorApp("test", 160, 90, panels = true, hasDesktop = false, validation = VulkanValidation.Core, card = sameAs(card),
        executor = new HeldExecutor, cache = null)) { app =>
        app.scene
        setScreen(app, screen)
        for (_ <- 0 until 3) {
          assert(app.nextFrame())
          ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 80f, 90f, 0xffffffff)
          app.draw(app.look(Pga3dMotor.id))
        }
        assert(!app.isWorldReady && colors(bytesOf(app)).max == 0 && colors(bytesOf(app)).min == -1 && colors(bytesOf(app, hasOverlay = false)).forall(_ == 0))
      }
    }
  }

  /** with a window that nobody sees */
  private def withWindow(card: VulkanPhysicalDevice)(body: ProstorApp => Unit): Unit =
    Using.resource(new ProstorApp("test", 160, 90, panels = true, hasDesktop = false, validation = VulkanValidation.Core, card = sameAs(card), cache = null, tell = _ => ()))(body)

  /** of the last picture: its colours without the overlay, the light it is made from and that of its middle */
  private def lastPicture(app: ProstorApp): (Seq[Byte], Seq[Byte], SeenPixel) = {
    Using.resource(app.shownPixels())(pixels => assert(pixels.width == 160 && pixels.height == 90))
    val shown = Using.resource(app.shownPixels(hasOverlay = false)) { pixels =>
      assert(pixels.width == 160 && pixels.height == 90)
      colors(pixels.await().toArray(ValueLayout.JAVA_BYTE).toSeq)
    }
    (shown, Using.resource(app.hdrPixels())(_.await().toArray(ValueLayout.JAVA_BYTE).toSeq), app.pixel(80, 45))
  }

  cardTest("a window that has another size, or another signal, and no frame in it yet gives its last picture, and then the new one") { card =>
    val hdr = Screen(VulkanSignal.Hdr10, white = 200, peak = 1000)
    for ((before, after) <- ArraySeq(Screen.neutral -> Screen.neutral, hdr -> hdr, Screen.neutral -> hdr, hdr -> Screen.neutral)) withWindow(card) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))
      val window = app.window.nn.handle
      def draw(): Unit = {
        ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 80f, 20f, 0xffffffff)
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
      }
      def turn(): Unit = {
        assert(app.nextFrame())
        draw()
      }

      setScreen(app, before)
      while (!app.isWorldReady || app.isChanging) turn()
      turn()
      val last = lastPicture(app)
      val file = Path.of("target", "pictures", "shown pixels of a window.png")
      app.savePng(file)
      val saved = Files.readAllBytes(file).toSeq

      glfwSetWindowSize(window, 200, 120)
      glfwIconifyWindow(window)
      setScreen(app, after)
      while (app.isChanging || app.width != 200) {
        assert(app.nextFrame())
        assert(lastPicture(app) == last, s"$before to $after, before a draw")
        draw()
        app.savePng(file)
        assert(!app.isDrawing && lastPicture(app) == last, s"$before to $after, after a draw without a picture")
        val arePanelsDrawnAgain = before.signal != VulkanSignal.Srgb8
        assert(arePanelsDrawnAgain || Files.readAllBytes(file).toSeq == saved)
      }

      glfwRestoreWindow(window)
      turn()
      assert(app.isDrawing && bytesOf(app).size == 4 * 200 * 120)
      glfwSetWindowSize(window, 160, 90)
      assert(app.nextFrame() && app.width == 160 && bytesOf(app, isOfWindow = false).size == 4 * 200 * 120)
      draw()
      assert(bytesOf(app).size == 4 * 160 * 90)
    }
  }

  cardTest("a window that has drawn nothing yet, for it is put away from the start, is black") { card =>
    withWindow(card) { app =>
      glfwIconifyWindow(app.window.nn.handle)
      emptyTurn(app)
      assert(!app.isDrawing && colors(bytesOf(app)).forall(_ == 0))
    }
  }
}
