package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.light.{Beam, Lamp, LampColor, LightGlsl}
import me.kright.prostor.model.{LinearColor, Material, Model, Placement, SolidMesh}
import me.kright.prostor.sky.*
import me.kright.prostor.smoke.{Smoke, SmokeKind}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What a sky and smoke need of an app they get under an environment that knows nothing of them too. */
class EnvironmentAroundSuite extends ProstorAppTests {
  private def picture(app: ProstorApp, from: Pga3dPoint, to: Pga3dPoint, fovY: Double): ArraySeq[Radiance] = {
    val camera = new FlyingCamera(from)
    camera.lookAt(to)
    assert(app.nextFrame())
    app.draw(app.look(camera.pose, fovY = fovY))(_ => ())
    val seen = HdrTestPixels.of(app.picture)(using app.device)
    for (y <- ArraySeq.range(0, 90); x <- ArraySeq.range(0, 160)) yield seen.nits(x, y)
  }

  cardTest("a sky under an environment of a program keeps its stars and the moon of an eye that is used to it") { card =>
    val towards = Pga3dVector(0, 0.6, 0.8)
    val night = Heavens(sun = Pga3dVector(0, -1, 0))
    val pictures = for (isAround <- ArraySeq(false, true)) yield {
      val sky = new EarthSky(night)
      Using.resource(headlessApp(card, frames = 100, environment = if (isAround) new PassingEnvironment(sky) else sky)) { app =>
        app.scene
        app.exposure = 1

        def shown(): ArraySeq[Radiance] = picture(app, Pga3dPoint(0, 2, 0), Pga3dPoint(0, 2, 0) + towards, fovY = 0.1)

        val dark = shown()
        sky.stars = FlatArray.from(ArraySeq(Star(towards, Illuminance(1e-6, 1e-6, 1e-6))))
        val starry = shown()
        sky.stars = StarPoints.none
        sky.heavens = night.copy(moon = Moon.facing(towards, north = Pga3dVector(0, 1, 0)))
        sky.moonAdaptation = 1
        val moonlit = shown()
        assert(starry.map(_.g).max > 100 * dark.map(_.g).max, s"the star, under another one: $isAround")
        assert(moonlit(45 * 160 + 80).g < 1, s"the moon, under another one: $isAround")
        ArraySeq(dark, starry, moonlit)
      }
    }
    assert(pictures(0) == pictures(1))
  }

  cardTest("a picture from a place that nobody looks from has the stars and the lamps under an environment of a program too, and the moon by its own exposure") { card =>
    val towards = Pga3dVector(0, 0.6, 0.8)
    val night = Heavens(sun = Pga3dVector(0, -1, 0))
    val pictures = for (isAround <- ArraySeq(false, true)) yield {
      val sky = new EarthSky(night)
      val smoke = new Smoke(sky, LightGlsl.airLight)
      Using.resource(headlessApp(card, frames = 100, environment = if (isAround) new PassingEnvironment(smoke) else smoke)) { app =>
        app.scene
        app.lights.add(Lamp(Beam.point(1000), LampColor.white, reach = 20), Placement.at(0, 3, 0))
        val camera = new FlyingCamera(Pga3dPoint(0, 2, 0))
        camera.lookAt(Pga3dPoint(0, 2, 0) + towards)
        assert(app.nextFrame())
        app.draw(app.look(Pga3dMotor.id))(_ => ())

        def shot(exposure: Double): ArraySeq[Int] = {
          val viewpoint = Displays.single(fovY = 0.1, 160.0 / 90).viewpoint(camera.pose, ArraySeq(DisplayArea(0, 0, 160, 90)))
          Using.resource(new SceneShot(app, viewpoint, 160, 90, exposure)) { shot =>
            val bytes = shot.await()
            ArraySeq.tabulate(160 * 90)(i => bytes.get(ValueLayout.JAVA_BYTE, i * 4L + 1) & 0xFF)
          }
        }

        val dark = shot(exposure = 1)
        sky.stars = FlatArray.from(ArraySeq(Star(towards, Illuminance(1e-6, 1e-6, 1e-6))))
        val starry = shot(exposure = 1)
        sky.stars = StarPoints.none
        sky.heavens = night.copy(moon = Moon.facing(towards, north = Pga3dVector(0, 1, 0)))
        sky.moonAdaptation = 0
        val whiteDisc = shot(exposure = 1)
        sky.moonAdaptation = 1
        val moonlit = shot(exposure = 1)
        assert(starry.max > dark.max + 50, s"the star, under another one: $isAround")
        app.exposure = 1
        assert(moonlit != whiteDisc && shot(exposure = 1) == moonlit, s"the moon does not ask what the windows are exposed by, under another one: $isAround")
        ArraySeq(dark, starry, moonlit)
      }
    }
    assert(pictures(0) == pictures(1))
  }

  cardTest("smoke under an environment of a program is lit by the lamps of the app") { card =>
    val pictures = for (isAround <- ArraySeq(false, true)) yield {
      val night = PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
      val smoke = new Smoke(night, LightGlsl.airLight)
      Using.resource(headlessApp(card, frames = 100, executor = _.run(), environment = if (isAround) new PassingEnvironment(smoke) else smoke)) { app =>
        app.exposure = 1
        app.build("coal")(Model(SolidMesh.box("coal", Pga3dAABB(Pga3dPoint(-9, -0.1, -9), Pga3dPoint(9, 0, 9))), Material("coal", baseColor = LinearColor.black, roughness = 1)))
        app.lights.add(Lamp(Beam.point(1000), LampColor.white, reach = 20), Placement.at(0, 3, 0))
        val source = smoke.source(SmokeKind.tyre)
        for (_ <- 0 until 60) {
          source.emit(Pga3dPoint(0, 0.5, 0), Pga3dVector(0, 0.6, 0), amount = 40)
          smoke.advance(1.0 / 60)
        }

        def shown(): ArraySeq[Radiance] = picture(app, Pga3dPoint(0, 1.5, -5), Pga3dPoint(0, 0.7, 0), fovY = 0.6)

        val smoky = ArraySeq.fill(3)(shown()).last
        smoke.reset()
        val clear = ArraySeq.fill(3)(shown()).last
        assert(smoky.map(_.g).max > 3 * clear.map(_.g).max, s"under another one: $isAround")
        smoky
      }
    }
    assert(pictures(0) == pictures(1))
  }

  cardTest("an environment that uses a sky and does not name it is told so by the first picture") { card =>
    val passing = new PassingEnvironment(new EarthSky(Heavens(sun = Pga3dVector(0, 1, 0))))
    val silent = new Environment {
      override val glsl: GlslPiece = passing.glsl
      override def lights: ArraySeq[DirectionalLight] = passing.lights
      override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = passing.write(list, viewpoint)
      override def below: Environment | Null = null
    }
    Using.resource(headlessApp(card, environment = silent)) { app =>
      app.scene
      assert(app.nextFrame())
      assert(intercept[IllegalStateException](app.draw(app.look(Pga3dMotor.id))(_ => ())).getMessage.nn.contains("names it as its `below`"))
    }
  }

  cardTest("F1 has the panels of a sky and of smoke under an environment of a program") { card =>
    val around = new PassingEnvironment(new Smoke(new EarthSky(Heavens(sun = Pga3dVector(0, 1, 0)))))
    Using.resource(new ProstorApp("test", 320, 200, new HeadlessRun(3), environment = around, inspector = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      val inspector = app.inspecting.nn
      for (panel <- ArraySeq(AppPanel.Sky, AppPanel.Smoke)) {
        inspector.show(panel)
        assert(inspector.shows(panel), panel)
      }
    }
  }
}
