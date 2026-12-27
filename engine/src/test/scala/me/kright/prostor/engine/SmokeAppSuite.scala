package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.panel.SmokePanel
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{ClearNoon, Displays, Environment, HdrTestPixels, ViewGroup}
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.model.{LinearColor, Material, Model, SolidMesh}
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.smoke.{Smoke, SmokeKind, SmokeSettings}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

class SmokeAppSuite extends ProstorAppTests {
  private def smokeApp(card: VulkanPhysicalDevice, smoke: Smoke, panels: Boolean = false): ProstorApp = {
    new ProstorApp("test", if (panels) 440 else 320, if (panels) 220 else 200, new HeadlessRun(Int.MaxValue), panels = panels, environment = smoke, validation = VulkanValidation.Core, card = sameAs(card), cache = null)
  }

  private def earthSky: EarthSky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))

  /** two seconds of a source over a floor */
  private def blow(app: ProstorApp, smoke: Smoke): Unit = {
    val floor = Pga3dAABB(Pga3dPoint(-30, -0.2, -30), Pga3dPoint(30, 0, 30))
    app.build("floor")(Model(SolidMesh.box("floor", floor), Material("floor", baseColor = LinearColor(0.3, 0.3, 0.3), roughness = 1)))
    val source = smoke.source(SmokeKind.tyre)
    for (i <- 0 until 120) {
      source.emit(Pga3dPoint(Math.sin(0.1 * i), 0.3, 6), Pga3dVector(0, 0.6, 0), amount = 40)
      smoke.advance(1.0 / 60)
    }
  }

  private def picture(app: ProstorApp): ArraySeq[Double] = {
    val camera = new FlyingCamera(Pga3dPoint(0, 2.5, 0))
    camera.lookAt(Pga3dPoint(0, 0.5, 6))
    assert(app.nextFrame())
    app.draw(app.look(camera.pose))
    val seen = HdrTestPixels.of(app.picture)(using app.device)
    for (y <- ArraySeq.range(4, 200, 12); x <- ArraySeq.range(4, 320, 12)) yield seen.nits(x, y).g
  }

  cardTest("smoke changes the picture; each of its settings changes it from the next frame on, and is taken back without a trace") { card =>
    val smoke = new Smoke(earthSky)
    Using.resource(smokeApp(card, smoke)) { app =>
      blow(app, smoke)
      val before = picture(app)
      val start = smoke.settings
      for (other <- ArraySeq(start.copy(texel = 0.01), start.copy(slices = 16), start.copy(firstCell = 0.8), start.copy(castsShadow = false))) {
        smoke.settings = other
        assert(picture(app) != before, other)
        smoke.settings = start
        assert(picture(app) == before, other)
      }
      smoke.reset()
      val none = picture(app)
      assert(none.zip(before).count((clear, smoky) => Math.abs(clear / smoky - 1) > 0.2) > before.size / 10)
    }
  }

  cardTest("smoke goes on without a step from a display into what a frame hides beside it, and on into the next display") { card =>
    val smoke = new Smoke(ClearNoon())
    Using.resource(new ProstorApp("test", 480, 200, new HeadlessRun(Int.MaxValue), environment = smoke, validation = VulkanValidation.Core, card = sameAs(card), cache = null,
      startWith = _ => AppSettings(border = 12))) { app =>
      blow(app, smoke)
      val camera = new FlyingCamera(Pga3dPoint(0, 1.2, 0))
      camera.lookAt(Pga3dPoint(0, 0.9, 6))

      def columns(): ArraySeq[ArraySeq[Double]] = {
        assert(app.nextFrame())
        // the smoke is ahead, where two displays of four meet; what is hidden is some 6 pixels
        val viewpoint = app.look(camera.pose, Displays.row(4, width = 0.4, height = 0.5, distance = 0.7, gap = 0.02))
        assert(viewpoint.groups.size == 7)
        app.draw(viewpoint)
        val seen = HdrTestPixels.of(app.picture)(using app.device)

        def column(group: ViewGroup, x: Int): ArraySeq[Double] = {
          for (y <- ArraySeq.range(20, 200, 10)) yield seen.nits(group.x + x, y + app.canvas.images.margin).g
        }

        val (left, hidden, right) = (viewpoint.groups(1), viewpoint.groups(5), viewpoint.groups(2))
        ArraySeq(column(left, left.width - 2), column(left, left.width - 1), column(hidden, 0), column(hidden, 1),
          column(hidden, hidden.width - 2), column(hidden, hidden.width - 1), column(right, 0), column(right, 1))
      }
      val smoky = columns()
      smoke.reset()
      val clear = columns()
      for (seam <- ArraySeq(1, 5); y <- smoky(seam).indices) {
        def step(i: Int): Double = Math.abs(smoky(i)(y) / smoky(i + 1)(y) - 1)
        assert(step(seam) < 1.5 * Math.max(step(seam - 1), step(seam + 1)) + 0.01, s"$seam $y")
      }
      assert(smoky(2).zip(clear(2)).count((seen, before) => Math.abs(seen / before - 1) > 0.2) > 5)
    }
  }

  test("fewer puffs are the same smoke in larger ones") {
    val counts = for (most <- ArraySeq(4096, 64)) yield {
      val smoke = new Smoke(ClearNoon())
      smoke.settings = SmokeSettings(mostPuffs = most)
      val source = smoke.source(SmokeKind.tyre)
      for (i <- 0 until 300) {
        source.emit(Pga3dPoint(0.1 * i, 0.3, 0), Pga3dVector(0, 0.6, 0), amount = 40)
        smoke.advance(1.0 / 60)
      }
      smoke.puffCount
    }
    assert(counts(0) > 100 && counts(1) > 10 && counts(1) <= 64)
  }

  cardTest("a text in place of one of its own changes the smoke while it is drawn") { card =>
    val smoke = new Smoke(ClearNoon())
    Using.resource(smokeApp(card, smoke)) { app =>
      blow(app, smoke)
      val before = picture(app)
      val hue = EngineGlsl("smoke_hue").text
      app.changeShaders(ArraySeq(new GlslReplacement("smoke_hue", hue.replace("exp(-depth * smokeHue)", "exp(-depth * vec3(3.0))"))))
      picture(app)
      assert(app.shadersFailure == null && picture(app) != before)
      app.changeShaders(ArraySeq.empty)
      picture(app)
      assert(picture(app) == before)
    }
  }

  cardTest("smoke is of one program at a time with the sky it is in, and of another one when that is closed") { card =>
    val smoke = new Smoke(earthSky)
    for (_ <- 0 until 2) Using.resource(smokeApp(card, smoke)) { app =>
      val refused = intercept[IllegalStateException](smokeApp(card, smoke))
      assert(refused.getMessage.nn.contains("is of another program") && refused.getSuppressed.nn.isEmpty)
      app.scene
      assert(picture(app).exists(_ > 100))
    }
    val sky = earthSky
    Using.resource(smokeApp(card, new Smoke(sky))) { _ =>
      val refused = intercept[IllegalStateException](smokeApp(card, new Smoke(sky)))
      assert(refused.getMessage.nn.contains("this sky is of another program") && refused.getSuppressed.nn.isEmpty)
    }
  }

  cardTest("clicks all over the panel of smoke give each value that is offered") { card =>
    val smoke = new Smoke(ClearNoon())
    Using.resource(smokeApp(card, smoke, panels = true)) { app =>
      val panel = new SmokePanel(smoke)
      val seen = mutable.HashSet[SmokeSettings]()
      for (y <- 24 until 240 by 8; x <- 8 until 440 by 12; isDown <- Seq(false, true, false)) {
        ImGui.getIO.addMousePosEvent(x.toFloat, y.toFloat)
        ImGui.getIO.addMouseButtonEvent(0, isDown)
        assert(app.nextFrame())
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(440f, 250f)
        if (ImGui.begin("smoke")) panel.draw()
        ImGui.end()
        app.draw(app.look(Pga3dMotor.id))(_ => ())
        seen += smoke.settings
      }
      assert(seen.map(settings => Math.round(settings.texel * 1e4)) == Set(24, 34, 48, 85) && seen.map(_.slices) == Set(16, 24, 32, 48))
      assert(seen.map(_.firstCell) == Set(0.25, 0.35, 0.5) && seen.map(_.mostPuffs) == Set(1024, 2048, 4096) && seen.map(_.farthest) == Set(280, 700, 1500) && seen.map(_.castsShadow) == Set(true, false) && seen.map(_.lamps) == Set(true, false))
    }
  }
}
