package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.panel.ScreenPanel
import me.kright.prostor.view.{Displays, Dot, TestDots}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.tone.{Screen, ToldTone}
import me.kright.prostor.vulkan.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** programs whose windows differ in what they can show */
class ScreensAppSuite extends ProstorAppTests {
  private val hdr = Screen(VulkanSignal.Hdr10, white = 200, peak = 1000)
  private val dots = ArraySeq(
    Dot(Pga3dPoint(-0.5, 0, 5), radius = 20, Dot.gray(3e3)),
    Dot(Pga3dPoint(0.5, 0, 5), radius = 20, Dot.gray(3e5)))

  private def pngOf(app: ProstorApp, name: String, window: Int = 0): Seq[Byte] = {
    val file = Path.of("target", "pictures", s"$name.png")
    app.savePng(file, window)
    Files.readAllBytes(file).toSeq
  }

  cardTest("each window is drawn for its own screen: formats by their signals, and the sRGB one as if it were alone") { card =>
    val displays = Displays.row(2, width = 1, height = 0.6, distance = 1)

    def shown(screens: ArraySeq[Screen]): (ArraySeq[VulkanFormat], ArraySeq[Seq[Byte]]) = Using.resource(headlessApp(card, frames = 4)) { app =>
      app.addWindow(160, 90)
      for ((screen, i) <- screens.zipWithIndex) setScreen(app, screen, window = i)
      showDots(app, dots, displays)
      (app.canvas.shown.map(_.info.format), app.canvas.shown.map(image => VulkanTestPixels.of(image.whole)(using app.device).bytes.toSeq))
    }

    val (_, alike) = shown(ArraySeq(Screen.neutral, Screen.neutral))
    for (screens <- ArraySeq(ArraySeq(hdr, Screen.neutral), ArraySeq(Screen.neutral, hdr))) {
      val (formats, pictures) = shown(screens)
      assert(formats == screens.map(_.signal.format))
      val plain = screens.indexOf(Screen.neutral)
      assert(pictures(plain) == alike(plain) && pictures(1 - plain) != alike(1 - plain))
    }
  }

  cardTest("a tone is told the screen of each display, at any scale of the picture") { card =>
    Using.resource(headlessApp(card, frames = 6)) { app =>
      val told = new ToldTone(app.canvas.tone)
      app.canvas.tone = told
      app.addWindow(100, 90)
      app.addWindow(130, 90)
      val screens = ArraySeq(hdr, Screen.neutral, hdr.copy(peak = 500))
      for ((screen, i) <- screens.zipWithIndex) setScreen(app, screen, window = i)
      for (scale <- ArraySeq(1.0, 0.7, 1.5)) {
        app.settings = app.settings.copy(scale = scale)
        assert(app.nextFrame())
        app.draw(app.look(Pga3dMotor.id, Displays.row(3, width = 0.6, height = 0.4, distance = 0.7, turn = 1)))(_ => ())
        assert(told.screens == screens && app.canvas.images.scale == scale)
      }
    }
  }

  cardTest("a number of a screen changes the next frame and no image, another signal the images alone; neither makes a pipeline the second time") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, panels = true)) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))

      def turn(screen: Screen): Seq[Byte] = {
        setScreen(app, screen)
        assert(app.nextFrame())
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
        shownBy(app).bytes.toSeq
      }

      val neutral = turn(Screen.neutral)
      val images = app.canvas.images
      assert(turn(Screen(gamma = 1.2)) != neutral && (app.canvas.images eq images))
      val bright = turn(hdr)
      assert((app.canvas.images ne images) && images.picture.color.isClosed)
      assert(turn(hdr.copy(peak = 400)) != bright)
      assert(turn(hdr) == bright)
      assert(turn(Screen.neutral) == neutral)
    }
  }

  cardTest("another signal waits for its images and pipelines, and with it all that is asked for after: then the picture is of the new settings in one nextFrame, and nothing compiles in it") { card =>
    val executor = new HeldExecutor
    Using.resource(headlessApp(card, run = new HeadlessRun(Int.MaxValue, loadsAtOnce = false), panels = true, executor = executor)) { app =>
      import app.given
      val eye = new AppEye(app)
      def pipelines: Int = app.device.lifetimes.live.collect { case program: VulkanProgram => program.pipelines.size }.sum
      def show(): Unit = app.draw(app.look(Pga3dMotor.id, Displays.row(2, width = 1, height = 0.6, distance = 1)))(_ => ())
      def turn(): Unit = {
        eye.follow()
        assert(app.nextFrame())
        app.text.line("3 of 10")
        show()
      }

      app.text
      executor.runAll()
      app.addWindow(100, 90)
      for (_ <- 0 until 3) turn()
      val (images, window) = (app.canvas.images, app.windows(0))
      setScreen(app, hdr)
      setScreen(app, hdr.copy(gamma = 1.3))
      for (_ <- 0 until 3) {
        turn()
        assert(app.isChanging && (app.canvas.images eq images) && window.shownOn == Screen.neutral && executor.held.size == 1)
      }
      executor.runAll()
      val made = pipelines
      assert(app.nextFrame())
      assert(!app.isChanging && window.shownOn == hdr.copy(gamma = 1.3) && app.canvas.screens == ArraySeq(window.shownOn, Screen.neutral))
      assert(app.canvas.shown.map(_.info.format) == ArraySeq(VulkanSignal.Hdr10.format, VulkanFormat.Rgba8))
      val taken = app.canvas.images
      show()
      for (_ <- 0 until 3) turn()
      assert(pipelines == made && (app.canvas.images eq taken) && executor.held.isEmpty)
    }
  }

  cardTest("a signal taken back while its images are made leaves the picture as it is; another one in its place is made for itself, not within a frame") { card =>
    val executor = new HeldExecutor
    Using.resource(headlessApp(card, run = new HeadlessRun(Int.MaxValue, loadsAtOnce = false), executor = executor)) { app =>
      emptyTurn(app)
      val images = app.canvas.images
      setScreen(app, hdr)
      emptyTurn(app)
      setScreen(app, Screen.neutral)
      executor.runAll()
      emptyTurn(app)
      assert(!app.isChanging && (app.canvas.images eq images) && executor.held.isEmpty)

      setScreen(app, hdr)
      emptyTurn(app)
      setScreen(app, hdr.copy(signal = VulkanSignal.ScRgb))
      executor.runAll()
      emptyTurn(app)
      assert(app.isChanging && (app.canvas.images eq images) && executor.held.size == 1)
      executor.runAll()
      emptyTurn(app)
      assert(!app.isChanging && app.canvas.shown(0).info.format == VulkanSignal.ScRgb.format)
    }
  }

  cardTest("a number waits for no executor and makes no image") { card =>
    val executor = new HeldExecutor
    Using.resource(headlessApp(card, run = new HeadlessRun(Int.MaxValue, loadsAtOnce = false), executor = executor)) { app =>
      emptyTurn(app)
      val images = app.canvas.images
      setScreen(app, Screen(gamma = 1.2))
      emptyTurn(app)
      assert(app.windows(0).shownOn == Screen(gamma = 1.2) && !app.isChanging && executor.held.isEmpty && (app.canvas.images eq images))
    }
  }

  cardTest("the first frame of an app, and that of a window that is added, are for the screens that are set for them") { card =>
    val executor = new HeldExecutor
    val saved = AppSettings().withScreen("test", hdr).withScreen("test 2", hdr.copy(signal = VulkanSignal.ScRgb))
    Using.resource(headlessApp(card, run = new HeadlessRun(Int.MaxValue, loadsAtOnce = false), start = saved, executor = executor)) { app =>
      emptyTurn(app)
      assert(app.canvas.shown.map(_.info.format) == ArraySeq(VulkanSignal.Hdr10.format))
      app.addWindow(100, 90)
      assert(app.nextFrame() && executor.held.isEmpty)
      assert(app.canvas.shown.map(_.info.format) == ArraySeq(VulkanSignal.Hdr10.format, VulkanSignal.ScRgb.format))
    }
  }

  cardTest("an app begins with the screens of its file; those of another machine change nothing and are in the next file") { card =>
    def shown(saved: AppSettings): Seq[Byte] = Using.resource(headlessApp(card, frames = 2, start = saved)) { app =>
      showDots(app, dots, Displays.single(1, 16.0 / 9))
      assert(AppSettings.parse(app.settings.text) == saved)
      shownBy(app).bytes.toSeq
    }

    val neutral = shown(AppSettings())
    assert(shown(AppSettings().withScreen("DP-9, 600x340 mm", hdr).withScreen("test 2", Screen(gamma = 2))) == neutral)
    assert(shown(AppSettings().withScreen("test", Screen(gamma = 1.2))) != neutral)
  }

  cardTest("a png of a screen of HDR, or a corrected one of 10 bits, is that of an sRGB screen nobody has corrected, panels and glare too") { card =>
    def saved(name: String, screen: Screen, isEye: Boolean): Seq[Byte] = Using.resource(headlessApp(card, frames = 3, panels = true)) { app =>
      import app.given
      setScreen(app, screen)
      if (isEye) new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))
      while (app.nextFrame()) {
        ImGui.setNextWindowPos(0f, 0f)
        if (ImGui.begin("panel")) ImGui.text("paper")
        ImGui.end()
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
        if (app.frameNumber == 2) pngOf(app, name)
      }
      Files.readAllBytes(Path.of("target", "pictures", s"$name.png")).toSeq
    }

    for (isEye <- ArraySeq(false, true)) {
      val plain = saved("screen-srgb", Screen.neutral, isEye)
      assert(saved("screen-hdr", hdr, isEye) == plain)
      assert(saved("screen-ten-bits", Screen(VulkanSignal.Srgb10, gamma = 1.4), isEye) == plain)
    }
  }

  cardTest("white of a panel is white paper of the screen: 200 cd/m2 of 1000, which SMPTE ST 2084 writes as 0.5793") { card =>
    Using.resource(headlessApp(card, frames = 1, panels = true)) { app =>
      setScreen(app, hdr)
      assert(app.nextFrame())
      ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 160f, 90f, 0xffffffff)
      app.draw(app.look(Pga3dMotor.id))(_ => ())
      val texel = shownBy(app).rgba(80, 45)
      val red = texel(0) | (texel(1) & 3) << 8
      assert(Math.abs(red - 0.5793 * 1023) <= 1)
    }
  }

  cardTest("images made while the signal changes are for the new one when they are taken") { card =>
    Using.resource(headlessApp(card)) { app =>
      val made = app.canvas.make(samples = 1)
      app.canvas.screens = ArraySeq(hdr)
      app.canvas.take(made)
      assert(app.canvas.shown(0).info.format == VulkanSignal.Hdr10.format && app.picture.samples == 1 && made.picture.color.isClosed)
    }
  }

  cardTest("screens that do not fit the windows are refused, and nothing has changed") { card =>
    Using.resource(headlessApp(card)) { app =>
      val images = app.canvas.images
      assert(intercept[IllegalArgumentException](app.canvas.screens = ArraySeq(hdr, hdr)).getMessage == "main: 2 screens for 1 windows")
      assert((app.canvas.images eq images) && app.canvas.screens == Screen.allNeutral)
    }
  }

  cardTest("clicks all over the panel reach every number and signal, none of them is refused, and the button brings back what was") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 400, height = 330, panels = true)) { app =>
      val window = app.windows(0)
      val panel = new ScreenPanel(app, window)

      def set: Screen = app.settings.screen(window.display)
      val seen = mutable.HashSet[Screen]()

      def turn(x: Int, y: Int, isDown: Boolean): Unit = {
        val before = set
        ImGui.getIO.addMousePosEvent(x.toFloat, y.toFloat)
        ImGui.getIO.addMouseButtonEvent(0, isDown)
        assert(app.nextFrame())
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(400f, 330f)
        if (ImGui.begin("screen")) panel.draw()
        ImGui.end()
        app.draw(app.look(Pga3dMotor.id))(_ => ())
        val isReset = set == Screen.neutral.sent(set.signal)
        if (before.white != set.white && !isReset) assert(Math.abs(set.black / set.white - before.black / before.white) < 1e-9)
        seen += set
      }

      setScreen(app, Screen(black = 1))
      for (y <- 24 until 320 by 8; x <- 8 until 400 by 24; isDown <- Seq(true, false)) turn(x, y, isDown)
      assert(seen.map(_.signal) == VulkanSignal.values.toSet)
      for (number <- 1 until Screen.neutral.productArity) assert(seen.map(_.productElement(number).toString).size > 3, Screen.neutral.productElementName(number))
      assert(seen.exists(screen => screen == Screen.neutral.sent(screen.signal) && screen.signal != VulkanSignal.Srgb8))
    }
  }
}
