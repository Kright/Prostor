package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{Displays, Dot, Exposure, HdrTestPixels, Radiance, TestDots}
import me.kright.prostor.imgui.ImGuiTexture
import me.kright.prostor.tone.{DisplayCanvas, PlainTone}
import me.kright.prostor.vulkan.*
import org.lwjgl.glfw.GLFW.{GLFW_KEY_F1, GLFW_KEY_F12, GLFW_KEY_W}

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** runs without a window */
class ProstorAppSuite extends ProstorAppTests {
  private val white = Radiance(1e5, 1e5, 1e5)

  cardTest("a run has the frames and the time it is told, each turn in one order: the input, the program, the passes") { card =>
    val steps = ArrayBuffer[String]()
    val run = new HeadlessRun(frames = 3, dt = 0.25, script = (frame, input) => {
      steps += s"input $frame"
      if (frame == 2) input.keys.set(GLFW_KEY_W, isDown = true)
    })
    Using.resource(headlessApp(card, run = run)) { app =>
      while (app.nextFrame()) {
        steps += s"program ${app.frameNumber} at ${app.time}, W ${app.input.wasPressed(GLFW_KEY_W)} ${app.input.isDown(GLFW_KEY_W)}"
        assert(app.dt == 0.25)
        app.draw(app.look(Pga3dMotor.id))(_ => steps += s"passes ${app.frameNumber}")
      }
      assert(!app.nextFrame() && app.frameNumber == 3 && app.glfw == null && app.window == null)
    }
    assert(steps == ArrayBuffer(
      "input 1", "program 1 at 0.25, W false false", "passes 1",
      "input 2", "program 2 at 0.5, W true true", "passes 2",
      "input 3", "program 3 at 0.75, W false true", "passes 3"))
  }

  cardTest("the program goes on when the GPU is done with the frame of two frames ago") { card =>
    Using.resource(headlessApp(card, frames = 8, width = 1600, height = 900)) { app =>
      while (app.nextFrame()) {
        val done = app.frames.history.completed
        if (app.frameNumber > 2) assert(done != null && done.number >= app.frameNumber - 2, s"in the turn ${app.frameNumber}")
        app.draw(app.look(Pga3dMotor.id)) { list => for (_ <- 0 until 20) list.render(app.picture.cleared)(_ => ()) }
      }
    }
  }

  cardTest("a pixel tells the light and the place of what is there, a png holds what is shown, the report names the passes") { card =>
    val folder = Path.of("target", "pictures", "run", card.name.replaceAll("[^A-Za-z0-9]+", "-"))
    if (Files.exists(folder)) Files.list(folder).forEach(Files.delete(_))
    val told = ArrayBuffer[String]()
    val run = new HeadlessRun(frames = 5, png = folder, every = 2, pixels = ArraySeq((80, 45), (2, 2)), report = true, tell = told += _)
    Using.resource(headlessApp(card, run = run)) { app =>
      app.exposure = Exposure.ofEv100(8)
      showDots(app, ArraySeq(Dot(ProstorAppTests.straightAhead, radius = 12, Dot.gray(200))), Displays.single(1.0, app.width.toDouble / app.height))

      val seen = app.pixel(80, 45)
      assert(Math.abs(seen.radiance.r / 200 - 1) < 1e-3 && Math.abs(seen.distance - 5) < 0.01 && !seen.isBackground)
      assert(app.pixel(2, 2).isBackground)
      val shown = shownBy(app)
      // 200 cd/m2 are 0.651 of the white of EV 8, 211 of 255 in sRGB
      assert(shown.rgba(80, 45).take(3).forall(byte => Math.abs(byte - 211) <= 1), shown.rgba(80, 45).toString)
      val saved = javax.imageio.ImageIO.read(folder.resolve("frame-0005.png").toFile).nn
      assert(shown.all.forall((x, y) => (saved.getRGB(x, y) >> 16 & 0xff) == shown.rgba(x, y)(0)))
    }
    assert(Files.list(folder).toArray.map(_.asInstanceOf[Path].getFileName.toString).toSet == Set("frame-0002.png", "frame-0004.png", "frame-0005.png"))
    assert(told.size == 3 && told(0).startsWith("pixel 80, 45: 200") && told(0).contains(" cd/m2, 5.00") && told(1) == "pixel 2, 2: 0.000 0.000 0.000 cd/m2, the background")
    assert(told(2).startsWith("frame 5, ms:") && Seq("main/cleared", "main/kept", "main/shown/0/tone").forall(told(2).contains(_)), told(2))
  }

  cardTest("a png by the name of a file is the last frame alone, of each window") { card =>
    val folder = Path.of("target", "pictures", "last", card.name.replaceAll("[^A-Za-z0-9]+", "-"))
    if (Files.exists(folder)) Files.list(folder).forEach(Files.delete(_))
    Using.resource(headlessApp(card, run = new HeadlessRun(frames = 4, png = folder.resolve("car.png")))) { app =>
      app.addWindow(40, 30)
      val displays = Displays.row(2, width = 1, height = 1, distance = 1)
      for (frame <- 1 to 4) {
        assert(app.nextFrame())
        app.draw(app.look(Pga3dMotor.id, displays))(_ => ())
        assert(Files.exists(folder.resolve("car.png")) == (frame == 4))
      }
    }
    assert(Files.list(folder).toArray.map(_.asInstanceOf[Path].getFileName.toString).toSet == Set("car.png", "car-1.png"))
    assert(javax.imageio.ImageIO.read(folder.resolve("car-1.png").toFile).nn.getWidth == 40)
  }

  cardTest("three displays in one window and in windows of their own: a place in the world is where its display shows it, on both sides of a seam") { card =>
    val displays = Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.6)
    val angles = Seq(-1.2, -0.52, -0.48, 0.1, 0.48, 0.52, 1.3)
    val places = angles.map(angle => Pga3dPoint(-20 * Math.sin(angle), 0, 20 * Math.cos(angle)))
    val dots = places.map(Dot(_, radius = 3, white)).to(ArraySeq)

    def check(app: ProstorApp): Unit = for ((place, angle) <- places.zip(angles)) {
      val i = if (angle < -0.5) 0 else if (angle < 0.5) 1 else 2
      val group = app.look(Pga3dMotor.id, displays).groups(i)
      val shift = Math.tan(angle - (i - 1)) / Math.tan(0.5)
      val x = group.x + (shift + 1) / 2 * group.width
      val pixel = app.pixel(x.toInt, group.height / 2)
      assert(!pixel.isBackground && pixel.radiance.r > 5e4, s"$angle at $x")
      val window = if (app.windows.size == 1) 0 else i
      val inWindow = x.toInt - app.canvas.areas(window).x
      assert(shownBy(app, window).rgba(inWindow, group.height / 2)(0) > 200, s"$angle in the window $window at $inWindow")
    }

    Using.resource(headlessApp(card, width = 481, height = 100)) { app =>
      showDots(app, dots, displays)
      check(app)
    }
    Using.resource(headlessApp(card, width = 160, height = 100)) { app =>
      app.addWindow(200, 80)
      app.addWindow(120, 60)
      showDots(app, dots, displays)
      assert(app.width == 480 && app.height == 100)
      assert(app.canvas.shown.map(image => (image.info.width, image.info.height)) == ArraySeq((160, 100), (200, 80), (120, 60)))
      check(app)
    }
  }

  cardTest("displays change while the program runs, and a window more is there from the next frame on") { card =>
    Using.resource(headlessApp(card, frames = 4)) { app =>
      val counts = ArrayBuffer[(Int, Int)]()
      while (app.nextFrame()) {
        val viewpoint = app.look(Pga3dMotor.id, Displays.row(count = app.frameNumber.toInt, width = 1, height = 1, distance = 1))
        counts += ((viewpoint.groups.size, app.windows.size))
        app.draw(viewpoint)(_ => ())
        if (app.frameNumber == 2) for (_ <- 0 until 2) app.addWindow(40, 30)
        if (app.frameNumber == 3) app.addWindow(20, 10)
      }
      assert(counts == ArrayBuffer((1, 1), (2, 1), (3, 3), (4, 4)) && app.width == 160 + 40 + 40 + 20)
    }
  }

  cardTest("a second view, a canvas of its own size and exposure, is drawn in the same frame and shown in a panel") { card =>
    Using.resource(headlessApp(card, frames = 4, width = 320, height = 200, panels = true)) { app =>
      import app.given
      val tone = app.scope(new PlainTone(app.glsl))
      val pane = app.scope(DisplayCanvas("pane", tone, 64, 64))
      val pass = app.scope(new TestDots(app.glsl))
      val dots = ArraySeq(Dot(Pga3dPoint(0, 0, -5), radius = 200, Radiance(0, 100, 0)))
      pane.exposure = Exposure.ofEv100(7)
      while (app.nextFrame()) {
        if (app.frameNumber == 3) pane.resize(100, 50)
        ImGui.setNextWindowPos(100f, 50f)
        ImGui.begin("pane")
        ImGui.image(ImGuiTexture.of(pane.shown(0).whole), 100f, 50f)
        val place = ImGui.getItemRectMin
        ImGui.end()

        val behind = Displays.single(1.0, pane.areas(0).aspect)
          .viewpoint(new FlyingCamera(Pga3dPoint(0, 0, 0), yaw = Math.PI).pose, pane.areas)
        app.draw(app.look(Pga3dMotor.id)) { list =>
          pane.begin(list)
          pass.draw(list, pane.picture, pane.picture.kept, behind, dots)
          pane.finish(list, behind)
        }
        val shown = shownBy(app).rgba(place.x.toInt + 50, place.y.toInt + 25)
        // the first frame of a window of ImGui is hidden
        if (app.frameNumber > 1) assert(shown(0) == 0 && shown(1) > 150 && shown(2) == 0, s"${app.frameNumber}: $shown")
      }
      assert(pane.picture.width == 100 && app.pixel(5, 5).radiance == Radiance(0, 0, 0))
    }
  }

  cardTest("two runs are the same bit for bit: what the script does, the steps of the physics, the picture and what is shown") { card =>
    def run(): (Pga3dPoint, Seq[Double], Seq[Seq[Int]]) = {
      val script = new HeadlessRun(frames = 30, dt = 1.0 / 90, script = (frame, input) => {
        input.keys.set(GLFW_KEY_W, isDown = frame > 5)
        input.wheel = if (frame == 10) 2 else 0
      })
      Using.resource(headlessApp(card, run = script, panels = true)) { app =>
        import app.given
        val pass = app.scope(new TestDots(app.glsl))
        val camera = new FlyingCamera(Pga3dPoint(1e4, 2, 3))
        val physics = new FixedStep(1.0 / 240)
        var height = 1.0
        while (app.nextFrame()) {
          camera.fly(app.input, app.dt)
          physics.advance(app.dt)(height *= 1.001)
          ImGui.text(s"${app.time}")
          val viewpoint = app.look(camera.pose)
          val dots = ArraySeq.tabulate(50)(i => Dot(Pga3dPoint(1e4 - 3 + i * 0.13, height + physics.share * 0.1, 12 + i % 3), radius = 9, Radiance(900.0 * i, 3e4, 5e3)))
          app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
        }
        val picture = HdrTestPixels.of(app.picture)
        val shown = shownBy(app)
        assert(shown.all.map(shown.rgba(_, _)).distinct.size > 20)
        (camera.position, picture.all.map((x, y) => picture.texel(x, y, 0)), shown.all.map(shown.rgba(_, _)))
      }
    }
    val first = run()
    val second = run()
    assert(first == second)
  }

  cardTest("an exception anywhere in the program leaves nothing open, and another program runs after it") { card =>
    final class Broken extends RuntimeException("broken on purpose")
    val places = Seq("before the loop", "in a turn", "in a panel", "in the passes", "inside a pass", "after the loop")
    for (place <- places) {
      val thrown = intercept[Broken] {
        Using.resource(headlessApp(card, frames = 3, panels = true)) { app =>
          import app.given
          app.scope(new VulkanBuffer[Float]("test/of_the_program", 100))
          if (place == "before the loop") throw new Broken
          while (app.nextFrame()) {
            val isTurn = app.frameNumber == 2
            if (isTurn && place == "in a turn") throw new Broken
            ImGui.begin("panel")
            if (isTurn && place == "in a panel") throw new Broken
            ImGui.end()
            app.draw(app.look(Pga3dMotor.id)) { list =>
              if (isTurn && place == "in the passes") throw new Broken
              list.render(app.picture.kept)(_ => if (isTurn && place == "inside a pass") throw new Broken)
            }
          }
          throw new Broken
        }
      }
      assert(thrown.getSuppressed.nn.isEmpty, s"$place: ${thrown.getSuppressed.nn.mkString("; ")}")
    }
    Using.resource(headlessApp(card, frames = 2))(emptyTurn(_))
  }

  cardTest("a turn whose frame was broken may be followed by the next one, if the program catches it") { card =>
    Using.resource(headlessApp(card, frames = 3)) { app =>
      emptyTurn(app)
      assert(app.nextFrame())
      intercept[IllegalStateException](app.draw(app.look(Pga3dMotor.id))(_ => throw new IllegalStateException("broken")))
      emptyTurn(app)
      assert(!app.nextFrame())
    }
  }

  cardTest("a turn that a script or the program broke with a panel open may be followed by another one") { card =>
    val run = new HeadlessRun(frames = 3, script = (frame, _) => if (frame == 1) throw new IllegalStateException("broken"))
    Using.resource(headlessApp(card, run = run, panels = true)) { app =>
      intercept[IllegalStateException](app.nextFrame())
      emptyTurn(app)
      assert(app.frameNumber == 2)
    }
  }

  cardTest("what cannot be made leaves nothing open: a device that is refused, a program that does not close its own is told") { card =>
    val refused = intercept[VulkanException](new ProstorApp("test", 80, 60, new HeadlessRun(1), validation = VulkanValidation.Core,
      needs = VulkanNeeds(extensions = ArraySeq("VK_TEST_no_such_thing")), card = sameAs(card), cache = null))
    assert(refused.getSuppressed.nn.isEmpty)

    val leak = intercept[VulkanLeakException] {
      Using.resource(headlessApp(card)) { app =>
        import app.given
        new VulkanBuffer[Float]("test/forgotten", 100)
      }
    }
    assert(leak.resources.map(_.label) == ArraySeq("test/forgotten"))
  }

  cardTest("steps out of their order are refused by name") { card =>
    def refusal(body: => Unit): String = intercept[IllegalStateException](body).getMessage.nn
    Using.resource(headlessApp(card)) { app =>
      val viewpoint = app.look(Pga3dMotor.id)
      assert(refusal(app.draw(viewpoint)(_ => ())) == "test: draw without a nextFrame before it")
      assert(refusal(app.pixel(1, 1)).contains("before the first draw"))
      assert(refusal(app.savePng(Path.of("target", "never.png"))) == "test: a picture is asked for before the first draw, there is none yet")
      assert(app.nextFrame())
      assert(refusal(app.nextFrame()).startsWith("test: nextFrame after nextFrame, without the draw"))
      assert(refusal(app.addWindow(10, 10)).contains("between nextFrame and draw"))
      assert(refusal(app.removeWindow(app.windows(0))).contains("between nextFrame and draw"))
      app.draw(viewpoint)(_ => ())
      assert(refusal(app.draw(viewpoint)(_ => ())) == "test: draw without a nextFrame before it")
    }
  }

  cardTest("F1 shows the panels and hides them again; without the inspector the key is the program's") { card =>
    def run(inspector: Boolean): Seq[Boolean] = {
      val run = new HeadlessRun(frames = 8, script = (frame, input) => input.keys.set(GLFW_KEY_F1, isDown = frame == 2 || frame == 6))
      Using.resource(new ProstorApp("test", 320, 200, run, inspector = inspector, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
        Seq.tabulate(8) { _ =>
          emptyTurn(app)
          val shown = shownBy(app)
          shown.all.exists((x, y) => shown.rgba(x, y).take(3).exists(_ > 0))
        }
      }
    }
    val withInspector = run(inspector = true)
    assert(!withInspector(0) && withInspector(3) && withInspector(4) && !withInspector(5) && !withInspector(7))
    assert(run(inspector = false).forall(!_))
  }

  cardTest("F12 saves the frame before with its number") { card =>
    val folder = Path.of("target", "pictures", "f12")
    val file = folder.resolve("test-frame-0002.png")
    Files.deleteIfExists(file)
    val run = new HeadlessRun(frames = 3, script = (frame, input) => input.keys.set(GLFW_KEY_F12, isDown = frame != 2))
    Using.resource(headlessApp(card, run = run, panels = true)) { app =>
      val inspector = app.scope(new AppInspector(app, folder))
      while (app.nextFrame()) {
        inspector.draw()
        app.draw(app.look(Pga3dMotor.id))(_ => ())
      }
    }
    assert(Files.exists(file) && Files.list(folder).toArray.length == 1)
  }
}
