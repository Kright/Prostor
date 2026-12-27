package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.monitors.{MonitorCount, MonitorRig}
import me.kright.prostor.view.{DisplayArea, Displays, Dot, TestDots}
import me.kright.prostor.vulkan.VulkanValidation
import org.lwjgl.glfw.GLFW.GLFW_KEY_M

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.{Random, Using}

/** programs that look through the monitors a player has measured */
class RigAppSuite extends ProstorAppTests {
  private val rig = MonitorRig(MonitorCount.Three, width = 0.6, distance = 0.6, leftTurn = 0.8, rightTurn = 0.8, frame = 0.03)

  cardTest("three windows, one over three monitors, and one whose driver hides the frames show the same on each monitor") { card =>
    val (width, height) = (96, 54)
    val hidden = 10
    val dots = {
      val random = new Random(4)
      ArraySeq.fill(60)(Dot(Pga3dPoint(random.between(-9.0, 9.0), random.between(-2.0, 2.0), random.between(1.0, 6.0)), radius = 5, Dot.gray(random.between(1e3, 1e5))))
    }

    /** the pixels of each monitor */
    def seen(firstWidth: Int, windows: Int, rig: MonitorRig, border: Int): ArraySeq[Seq[Seq[Int]]] =
      Using.resource(headlessApp(card, frames = 3, width = firstWidth, height = height, start = AppSettings(samples = 1, border = border))) { app =>
        import app.given
        for (_ <- 1 until windows) app.addWindow(width, height)
        val pass = app.scope(new TestDots(app.glsl))
        while (app.nextFrame()) {
          val viewpoint = app.look(Pga3dMotor.id, rig)
          app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
        }
        val shown = ArraySeq.tabulate(windows)(shownBy(app, _))
        ArraySeq.tabulate(3) { i =>
          val (pixels, left) = if (windows == 3) (shown(i), 0) else (shown(0), i * (width + rig.hiddenPixels))
          for (y <- 0 until height; x <- 0 until width) yield pixels.rgba(left + x, y)
        }
      }

    val ofThree = seen(width, windows = 3, rig, border = 0)
    assert(ofThree.forall(_.distinct.size > 3))
    assert(seen(3 * width, windows = 1, rig, border = 0) == ofThree)
    assert(seen(3 * width + 2 * hidden, windows = 1, rig.copy(hiddenPixels = hidden), border = 0) == ofThree)
    for (bordered <- ArraySeq(seen(width, windows = 3, rig, border = 16), seen(3 * width + 2 * hidden, windows = 1, rig.copy(hiddenPixels = hidden), border = 16));
         (before, after) <- ofThree.zip(bordered)) assert(before.zip(after).count(_ != _) < before.size / 50)
  }

  cardTest("a rig of the settings is what the next frame is looked through; without one it is a guess") { card =>
    Using.resource(headlessApp(card)) { app =>
      assert(app.rig == MonitorRig())
      emptyTurn(app)
      app.settings = app.settings.copy(rigs = Map("another" -> rig.copy(width = 1)))
      emptyTurn(app)
      assert(app.rig == MonitorRig())
      app.settings = AppSettings()
      app.monitors.rig = rig
      assert(app.rig == MonitorRig() && !app.monitors.isTold && app.nextFrame() && app.monitors.isTold && app.rig == rig)
      app.draw(app.look(Pga3dMotor.id, app.rig))
      assert(AppSettings.parse(app.settings.text).rigs == Map("test" -> rig))
      app.monitors.rig = MonitorRig()
      assert(app.settings.rigs.isEmpty)
    }
  }

  cardTest("a run as over three monitors has three displays by itself, the field of view of the program is that of the middle one, and panels are there") { card =>
    Using.resource(new ProstorApp("test", 96, 54, new HeadlessRun(frames = 9, isOverThree = true), validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      assert(app.width == 3 * 96 && app.monitors.areThree && app.nextFrame())
      val one = Displays.single(0.7, 96.0 / 54).viewpoint(Pga3dMotor.id, ArraySeq(DisplayArea(0, 0, 96, 54))).groups(0).cameras(0)
      val groups = app.look(Pga3dMotor.id, fovY = 0.7).groups
      assert(groups.map(group => (group.x, group.width)) == ArraySeq((0, 96), (96, 96), (192, 96)))
      for (place <- ArraySeq(Pga3dPoint(1, 2, 9), Pga3dPoint(-0.4, 0.1, 5))) {
        val (own, other) = (groups(1).cameras(0).placeOf(place).get, one.placeOf(place).get)
        assert(Math.abs(own.x - other.x) < 1e-12 && Math.abs(own.y - other.y) < 1e-12)
      }
      assert(app.middleDisplay == DisplayArea(96, 0, 96, 54) && app.monitors.canShowThree)

      assert(app.look(Pga3dMotor.id, app.rig).groups.size == 3)
      app.look(new OrbitCamera(OrbitView(Pga3dPoint(0, 0, 0), distance = 5)))
      assert(app.middleDisplay == DisplayArea(0, 0, 288, 54) && !app.monitors.canShowThree)
      app.draw(app.look(Pga3dMotor.id))
      assert(app.monitors.canShowThree)

      app.monitors.rig = MonitorRig(MonitorCount.One)
      emptyTurn(app)
      assert(app.look(Pga3dMotor.id).groups.size == 1 && !app.monitors.areThree)
    }
  }

  cardTest("a field of view that the player has told takes the place of the program's, one for a single display and one for three; zoom is of it, and without it all is as before") { card =>
    for (isOverThree <- Seq(false, true)) {
      Using.resource(new ProstorApp("test", 96, 54, new HeadlessRun(frames = 9, isOverThree = isOverThree), validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
        assert(app.nextFrame())
        /** twice the tangent of half the angle of the middle one */
        def height(zoom: Double = 1): Double = {
          val groups = app.look(Pga3dMotor.id, fovY = 0.8, zoom).groups
          val camera = groups(groups.size / 2).cameras(0)
          1 / (camera.placeOf(Pga3dPoint(0, 0, 1)).get.y - camera.placeOf(Pga3dPoint(0, 1, 1)).get.y)
        }
        val untold = height()
        assert(Math.abs(untold - 2 * Math.tan(0.4)) < 1e-9 && Math.abs(height(zoom = 2) - untold / 2) < 1e-9)
        app.draw(app.look(Pga3dMotor.id))

        val rig = MonitorRig(width = 0.6, distance = 0.7).withScale(isOverThree, 0.5)
        app.monitors.rig = rig
        emptyTurn(app)
        val told = 0.6 * 54 / 96 / 0.35
        assert(Math.abs(height() - told) < 1e-9 && Math.abs(height(zoom = 2) - told / 2) < 1e-9)
        app.monitors.rig = rig.withScale(isOverThree, null).withScale(!isOverThree, 0.5)
        emptyTurn(app)
        assert(Math.abs(height() - untold) < 1e-9)
      }
    }
  }

  cardTest("the panel of the monitors is opened by its name and not by F1; what it is told goes into the settings, its rings over the picture and away") { card =>
    Using.resource(new ProstorApp("test", 1200, 800, new HeadlessRun(frames = Int.MaxValue, script = (frame, input) => input.keys.set(GLFW_KEY_M, isDown = frame == 1)), inspector = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      val inspector = app.inspecting.nn
      inspector.showsPanels = true
      assert(!inspector.shows(AppPanel.Monitors))
      inspector.showsPanels = false

      def turn(x: Int, y: Int, isDown: Boolean): Unit = {
        ImGui.getIO.addMousePosEvent(x.toFloat, y.toFloat)
        ImGui.getIO.addMouseButtonEvent(0, isDown)
        assert(app.nextFrame())
        if (app.input.wasPressed(GLFW_KEY_M)) app.inspecting.nn.show(AppPanel.Monitors)
        app.draw(app.look(Pga3dMotor.id, app.rig))
      }

      val tones = mutable.HashSet(app.canvas.tone)
      val rigs = mutable.HashSet[MonitorRig]()
      for (y <- 120 until 740 by 12; x <- 700 until 1000 by 40; isDown <- ArraySeq(true, false)) {
        turn(x, y, isDown)
        tones += app.canvas.tone
        rigs ++= app.settings.rigs.get("test")
      }
      assert(tones.size == 2 && rigs.size > 20)
      val bottom = (120 until 800 by 10).takeWhile { y =>
        for (_ <- 0 until 2) turn(900, y, isDown = false)
        ImGui.getIO.getWantCaptureMouse
      }.last
      assert(bottom > 400 && bottom < 720, "it is as high as what it holds")
      inspector.showsPanels = false
      assert(!inspector.shows(AppPanel.Monitors))
    }
  }
}
