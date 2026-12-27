package me.kright.prostor.engine

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{Exposure, Illuminance, Radiance}
import me.kright.prostor.sky.*
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.vulkan.*

import java.time.Instant
import scala.collection.immutable.ArraySeq
import scala.util.Using

class EarthSkySuite extends ProstorAppTests {
  private def skyApp(card: VulkanPhysicalDevice, sky: EarthSky): ProstorApp = {
    new ProstorApp("test", 160, 90, new HeadlessRun(100), environment = sky, validation = VulkanValidation.Core, card = sameAs(card), cache = null)
  }

  private def lightFrom(app: ProstorApp, towards: Pga3dVector): Radiance = {
    val camera = new FlyingCamera(Pga3dPoint(0, 2, 0))
    camera.lookAt(camera.position + towards)
    assert(app.nextFrame())
    app.draw(app.look(camera.pose, fovY = 0.1))(_ => ())
    app.pixel(80, 45).radiance
  }

  cardTest("the sun is where the almanac has it, over the place and at the moment that were chosen, and goes with the time") { card =>
    val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
    Using.resource(skyApp(card, sky)) { app =>
      app.scene
      app.exposure = Exposure.ofEv100(33)
      val noon = TestPlace.moscow.at(TestPlace.summerDay).sun
      assert(noon.y > 0.8 && noon.z > 0 && lightFrom(app, noon).g > 1e8, "high in the south")

      val evening = TestPlace.summerDay.plusSeconds(8 * 3600)
      sky.heavens = TestPlace.moscow.at(evening)
      val low = SkyEnvironment.lightsAt(sky.planet, sky.heavens).head.towards
      assert(low.x < -0.5 && lightFrom(app, low).r > 1e6, "low in the west")
      assert(low.y > sky.heavens.sun.y + 1e-4, "the air lifts it")
      app.exposure = Exposure.ofEv100(15)
      assert(lightFrom(app, noon).g < 1e5)
    }
  }

  cardTest("clouds are set while a program runs, smoke may be in the air under them; a sky that was made without them refuses them") { card =>
    val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay), clouds = Clouds.none, detail = CloudsDetail(side = 512, seconds = 0.05))
    val app = new ProstorApp("test", 160, 90, new HeadlessRun(100), environment = new Smoke(sky), validation = VulkanValidation.Core, card = sameAs(card), cache = null)
    Using.resource(app) { app =>
      app.scene
      val up = Pga3dVector(0.3, 1, 0)
      val blue = lightFrom(app, up)
      sky.clouds = Clouds(cover = 1)
      for (_ <- 0 until 20) {
        sky.advance(app.dt)
        lightFrom(app, up)
      }
      val grey = lightFrom(app, up)
      assert(blue.b > 1.8 * blue.r && grey.b < 1.2 * grey.r && grey.g > 1.5 * blue.g, s"$blue $grey")
      sky.clouds = Clouds.none
      assert(lightFrom(app, up) == blue)
    }
    val clear = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
    Using.resource(skyApp(card, clear)) { app =>
      clear.clouds = Clouds()
      app.scene
      assert(intercept[IllegalStateException](lightFrom(app, Pga3dVector(0, 1, 0.1))).getMessage.nn.contains("made without clouds"))
    }
  }

  cardTest("the stars of a sky are drawn, through smoke too, and its moon has the face it is given, for an eye that is used to its light") { card =>
    val towards = Pga3dVector(0, 0.6, 0.8)
    val night = Heavens(sun = Pga3dVector(0, -1, 0))
    for (hasSmoke <- ArraySeq(false, true)) {
      val sky = new EarthSky(night)
      val app = new ProstorApp("test", 160, 90, new HeadlessRun(100), environment = if (hasSmoke) new Smoke(sky) else sky, validation = VulkanValidation.Core, card = sameAs(card), cache = null)
      Using.resource(app) { app =>
        app.scene
        app.exposure = 1
        def brightest(): Double = {
          lightFrom(app, towards)
          (for (y <- 43 to 47; x <- 78 to 82) yield app.pixel(x, y).radiance.g).max
        }

        val dark = brightest()
        sky.stars = FlatArray.from(ArraySeq(Star(towards, Illuminance(1e-6, 1e-6, 1e-6))))
        sky.starsFlow = false
        val inOne = brightest()
        assert(inOne > 100 * dark)
        sky.starsFlow = true
        val shared = brightest()
        assert(shared < 0.9 * inOne && shared > 0.2 * inOne)
        sky.stars = StarPoints.none
        assert(brightest() == dark)

        sky.moonAdaptation = 0
        sky.heavens = night.copy(moon = Moon.facing(towards, north = Pga3dVector(0, 1, 0)))
        val even = brightest()
        val grey = ArrayView2dFlat[Float](2, 2)
        for (row <- 0 until 2; column <- 0 until 2) grey(row, column) = 0.5f
        sky.moonMap = new MoonMap(grey)
        assert(even > 100 && Math.abs(brightest() / even - 0.5) < 0.01)
        sky.moonAdaptation = 1
        assert(brightest() < 1)
      }
    }
  }

  cardTest("a sky has its lights before it has a device and before the first picture, by what is set, under clouds too") { card =>
    for (clouds <- ArraySeq(null, Clouds(0.7))) {
      val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay), clouds = clouds)
      val noon = sky.lights
      assert((noon.head.towards - sky.heavens.sun).norm < 1e-3 && noon.head.illuminance.g > 5e4)
      Using.resource(skyApp(card, sky)) { app =>
        assert(app.environment.lights == noon)
        sky.heavens = TestPlace.moscow.at(TestPlace.summerDay.plusSeconds(12 * 3600))
        assert(app.environment.lights.forall(_.illuminance.g < 10))
      }
    }
  }

  cardTest("a sky is of one program at a time, and of another one when that is closed") { card =>
    val sky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))
    for (_ <- 0 until 2) Using.resource(skyApp(card, sky)) { app =>
      val refused = intercept[IllegalStateException](skyApp(card, sky))
      assert(refused.getMessage.nn.contains("is of another program") && refused.getSuppressed.nn.isEmpty)
      app.scene
      val light = lightFrom(app, Pga3dVector(0, 0.2, -1))
      assert(light.b > light.r && light.b > 1000)
    }
  }
}
