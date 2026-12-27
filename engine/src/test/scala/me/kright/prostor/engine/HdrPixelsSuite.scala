package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.monitors.{MonitorCount, MonitorRig}
import me.kright.prostor.view.*

import java.lang.Float.float16ToFloat
import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** the light of a frame in the memory of the program */
class HdrPixelsSuite extends ProstorAppTests {
  private val light = Radiance(6000, 200, 1500)
  private val wall = ArraySeq(Dot(Pga3dPoint(0, 0, 5), radius = 2000, light))

  private def isNear(seen: Radiance, expected: Radiance): Boolean =
    Seq(seen.r -> expected.r, seen.g -> expected.g, seen.b -> expected.b).forall((a, b) => Math.abs(a / b - 1) < 0.002)

  private def turn(app: ProstorApp, pass: TestDots, dots: ArraySeq[Dot], displays: Displays | Null = null): Unit = {
    val viewpoint = if (displays == null) app.look(Pga3dMotor.id) else app.look(Pga3dMotor.id, displays)
    app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
  }

  cardTest("a wall of a known light reads as it in every pixel, whatever the exposure, the eye and the settings are, as large as the scene and not as the window") { card =>
    for (settings <- ArraySeq(AppSettings(), AppSettings(scale = 0.5, border = 16), AppSettings(samples = 1, scale = 1.5, eye = EyeSettings(glare = 10))); exposure <- ArraySeq(1e-5, 1e-2)) {
      Using.resource(headlessApp(card, start = settings)) { app =>
        import app.given
        val pass = app.scope(new TestDots(app.glsl))
        val eye = new AppEye(app)
        while (app.nextFrame()) {
          eye.follow()
          app.exposure = exposure
          turn(app, pass, wall)
        }
        app.exposure = 1
        Using.resource(app.hdrPixels()) { pixels =>
          assert(pixels.width == Math.round(160 * settings.scale) && pixels.height == Math.round(90 * settings.scale) && pixels.exposure == exposure)
          for (y <- 0 until pixels.height by 7; x <- 0 until pixels.width by 7) assert(isNear(pixels.radiance(x, y), light), s"$x, $y: ${pixels.radiance(x, y)}")
          assert(isNear(pixels.radiance(pixels.width - 1, pixels.height - 1), app.pixel(app.width - 1, app.height - 1).radiance))
          val halves = pixels.await().toArray(ValueLayout.JAVA_SHORT)
          assert(halves.length == 4 * pixels.width * pixels.height && Math.abs(float16ToFloat(halves(0)) * pixels.nitsOfOne / light.r - 1) < 0.002)
        }
      }
    }
  }

  cardTest("they are of the last frame drawn, and stay so while the next ones are drawn; nobody waits; before the first there are none") { card =>
    Using.resource(headlessApp(card, frames = 1000)) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))
      assert(intercept[IllegalStateException](app.hdrPixels()).getMessage.nn.contains("before the first draw"))
      assert(app.nextFrame())
      turn(app, pass, wall)
      val shown = app.exposure
      Using.resource(app.hdrPixels()) { pixels =>
        while (pixels.ready == null) {
          assert(app.nextFrame())
          app.exposure = 1e-3
          turn(app, pass, wall.map(_.copy(nits = Dot.gray(1))))
        }
        assert(pixels.exposure == shown && isNear(pixels.radiance(80, 45), light))
      }
      assert(app.nextFrame())
      app.settings = app.settings.copy(scale = 0.5)
      turn(app, pass, wall)
      assert(app.nextFrame())
      Using.resource(app.hdrPixels())(pixels => assert(app.width == 80 && pixels.width == 160 && isNear(pixels.radiance(80, 45), light)))
      turn(app, pass, wall)
      Using.resource(app.hdrPixels())(pixels => assert(pixels.width == 80))
    }
  }

  cardTest("each window gives what stands in it: displays side by side of one window are one picture, without what their frames hide") { card =>
    val rig = MonitorRig(MonitorCount.Three, width = 0.6, distance = 0.6, leftTurn = 0.8, rightTurn = 0.8, frame = 0.03)
    val lamps = ArraySeq(Pga3dPoint(4, 0, 2), Pga3dPoint(0, 0, 5), Pga3dPoint(-4, 0, 2)).zip(ArraySeq(100.0, 2000.0, 30_000.0)).map((place, nits) => Dot(place, radius = 30, Dot.gray(nits)))

    /** of the middle of each monitor */
    def seen(windows: Int): Seq[Double] = Using.resource(headlessApp(card, frames = 2, width = 96 * 3 / windows, height = 54, start = AppSettings(border = 16))) { app =>
      import app.given
      for (_ <- 1 until windows) app.addWindow(96, 54)
      val pass = app.scope(new TestDots(app.glsl))
      while (app.nextFrame()) {
        val viewpoint = app.look(Pga3dMotor.id, rig)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, lamps))
      }
      (0 until windows).flatMap(window => Using.resource(app.hdrPixels(window)) { pixels =>
        assert(pixels.width == app.windows(window).width && pixels.height == 54)
        (48 until pixels.width by 96).map(pixels.radiance(_, 27).g)
      })
    }

    val ofOne = seen(windows = 1)
    assert(ofOne.zip(ArraySeq(100.0, 2000.0, 30_000.0)).forall((nits, expected) => Math.abs(nits / expected - 1) < 0.002), ofOne)
    assert(seen(windows = 3) == ofOne)
  }
}
