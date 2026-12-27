package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.view.Displays
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.{LinearColor, Material, Model, Placement}
import me.kright.prostor.scene.TestShapes
import me.kright.prostor.sky.{Clouds, EarthSky, Heavens}
import me.kright.prostor.stars.{BrightStars, MoonFace}

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** a field with trees under the stars and the moon of an hour and a place */
object NightScenes {
  private val latitude = Math.toRadians(48)

  /** @param azimuth radians from the north to the east, where the middle of the picture looks
   * @param twinkle  `EarthSky.twinkle`, at a moment that is the same each time
   * @param putLamps by default there is none */
  private def field(name: String, shows: String, heavens: => Heavens, azimuth: Double, height: Double, leastNits: Double, clouds: Clouds | Null = null, displays: Int = 1,
                    isTimed: Boolean = false, twinkle: Double = 0, putLamps: ProstorApp => Unit = _ => ()): BenchScene = {
    val (width, imageHeight) = if (displays == 1) (1280, 800) else (2560 * displays, 1440)
    val views = if (displays == 1) Displays.single(fovY = 1, aspect = 1.6) else Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.62)
    // the eye starts at what it gets used to at last: a scene is 8 frames
    new BenchScene(name, shows, width, imageHeight, displays, settings = AppSettings(eye = EyeSettings(leastNits = leastNits)), isTimed = isTimed,
      environment = _ => skyOf(heavens, clouds, twinkle))((app, _) => {
      app.build("ground")(StreetModels.square(2000))
      val trees = ArraySeq.tabulate(40)(i => Placement.at(((i * 37) % 41 - 20) * 5.0, 0, 25 + (i * 23) % 37))
      app.build("tree", FlatArray.from(trees))(StreetModels.tree(new Random(1)))
      putLamps(app)
      val eye = new AppEye(app)
      eye.adaptation.nits = leastNits
      val camera = new FlyingCamera(Pga3dPoint(0, 1.7, 0))
      camera.yaw = Math.PI + azimuth
      camera.pitch = height
      () => {
        eye.follow()
        BenchView(app.look(camera.pose, views))
      }
    })
  }

  private def skyOf(heavens: Heavens, clouds: Clouds | Null, twinkle: Double): EarthSky = {
    val sky = new EarthSky(heavens, clouds = clouds, stars = BrightStars.load(), moonMap = MoonFace.load())
    sky.twinkle = twinkle
    sky.advance(100)
    sky
  }

  /** cars in a bend of a road, those that go away on the left, those that come on the right, and the lanterns of a village */
  private def farRoad(app: ProstorApp): Unit = {
    def put(name: String, lamp: Lamp, places: ArraySeq[Placement]): Unit = {
      val glowing = app.build(name, FlatArray.from(places))(
        Model(TestShapes.sphere(rings = 8), Material(name, baseColor = LinearColor.black, emission = LinearColor(lamp.color.r, lamp.color.g, lamp.color.b))))
      app.lights.add(lamp, glowing.root, "sphere")
    }

    val cars = ArraySeq.tabulate(8)(i => 400 * Math.pow(1.3, i)).zipWithIndex
    def pairs(aside: Int => Double): ArraySeq[Placement] =
      for ((metres, i) <- cars; side <- ArraySeq(-0.7, 0.7)) yield Placement.at(aside(i) * metres + side, 0.7, metres, yaw = Math.PI, scale = 0.08)

    put("head", Lamp(Beam.cone(candela = 60, inner = 0.7, outer = 1.2), LampColor.ofKelvin(3200)), pairs(-0.06 - 0.05 * _))
    put("tail", Lamp(Beam.cone(candela = 8, inner = 0.7, outer = 1.2), LampColor.like(1, 0.03, 0.02)), pairs(0.05 + 0.03 * _))
    put("lantern", Lamp(Beam.point(600), LampColor.ofKelvin(2000)), ArraySeq.tabulate(12)(i => Placement.at(1300 + 90 * i, 6, 4000 + 60 * (i * 5 % 7), scale = 0.2)))
  }

  val all: ArraySeq[BenchScene] = ArraySeq(
    field("night-sky", "Orion and Sirius over a field without a lamp", Heavens.over(latitude, dayOfYear = 20, solarHour = 22).copy(moon = null),
      azimuth = Math.PI, height = 0.44, leastNits = 3e-4, isTimed = true),
    field("night-sky-wide", "the same on three displays: a star is of the size of a pixel on each, and dimmer near the horizon", Heavens.over(latitude, dayOfYear = 20, solarHour = 22).copy(moon = null),
      azimuth = Math.PI, height = 0.25, leastNits = 3e-4, displays = 3, isTimed = true),
    field("night-twinkle", "the sky of `night-sky` while its stars twinkle, the low ones most and each colour by itself", Heavens.over(latitude, dayOfYear = 20, solarHour = 22).copy(moon = null),
      azimuth = Math.PI, height = 0.25, leastNits = 3e-4, twinkle = 1),
    field("night-road", "tail lamps, headlamps and the lanterns of a village far off have their colours in a black night", Heavens.over(latitude, dayOfYear = 20, solarHour = 22).copy(moon = null),
      azimuth = Math.PI, height = 0.1, leastNits = 3e-4, putLamps = farRoad),
    field("night-moon", "the crescent with the light of the Earth on its dark side, and stars between clouds after dusk",
      Heavens.over(latitude, dayOfYear = 60, solarHour = 18.6).withMoon(0.08), azimuth = Math.toRadians(262), height = 0.25, leastNits = 6e-3, clouds = Clouds(cover = 0.25)))
}
