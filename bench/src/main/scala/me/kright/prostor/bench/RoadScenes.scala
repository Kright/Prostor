package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.{AppEye, AppSettings}
import me.kright.prostor.examples.street.*
import me.kright.prostor.light.{LightSettings, ShadowFilter}
import me.kright.prostor.model.{LinearColor, Material, MeshPart, Model, Node, Placement, SolidMesh}
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.view.Displays

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What a game of cars draws: from the seat, with rays, a cabin that mirrors no sky before a road through grass and trees of cards. */
object RoadScenes {
  /** what is seen from the seat of a [[CarModel]] and more of it than that has */
  private def cabin(using Arena): Model = {
    val trim = Material("trim", baseColor = LinearColor(0.03, 0.03, 0.03), roughness = 0.9, specular = 0)
    def box(name: String, x: Double, y: Double, z: Double, toX: Double, toY: Double, toZ: Double): MeshPart = MeshPart(SolidMesh.box(name, x, y, z, toX, toY, toZ), trim)

    Model(Node("trim", parts = ArraySeq(
      box("dashboard", -0.7, 0.9, 0.45, 0.7, 1.09, 0.8),
      box("binnacle", 0.18, 1.09, 0.45, 0.54, 1.13, 0.7),
      box("door", 0.68, 0.8, -0.9, 0.74, 1.05, 0.8),
      box("door", -0.74, 0.8, -0.9, -0.68, 1.05, 0.8))))
  }

  private def road(name: String, shows: String, sky: => EarthSky, settings: AppSettings = AppSettings()): BenchScene = {
    new BenchScene(name, shows, width = 7680, height = 1440, displays = 3, settings = settings, hasRays = true, isTimed = true, environment = _ => sky)((app, _) => {
      val random = new Random(11)

      def beside(count: Int, near: Double, far: Double, from: Double, to: Double): FlatArray[Placement] = FlatArray.from(ArraySeq.tabulate(count)(i => Placement.at(
        (if (i % 2 == 0) 1 else -1) * random.between(near, far), 0.1, random.between(-150.0, 250.0), yaw = random.between(0, 2 * Math.PI), scale = random.between(from, to))))

      app.build("ground")(StreetModels.ground(ArraySeq(StreetPiece(Placement.at(0, 0, -300), 900))))
      app.build("tufts", beside(9000, near = 7.5, far = 45, from = 0.5, to = 1.1))(CardScenes.cards("tuft", 2, width = 0.9, height = 0.6, CardScenes.thin("blades", CardScenes.blades)))
      app.build("firs", beside(700, near = 14, far = 100, from = 0.7, to = 1.3))(CardScenes.cards("fir", 3, width = 4.5, height = 9, CardScenes.thin("needles", CardScenes.needles)))
      app.build("trees", beside(60, near = 9, far = 30, from = 0.8, to = 1.2))(StreetModels.tree(new Random(1)))
      val lanterns = Street.lamps(app.lights, app.load(Street.lantern, FlatArray.from(repeatingStreet(120).lanterns)))

      val car = app.build("car")(CarModel())
      val trim = app.build("trim")(cabin)
      val lamps = new CarLamps(app.lights, car)
      app.lights.addPreciseBox(car.root, CarModel.cabinBox.expand(0.15))
      val stand = Placement.at(-1.9, 0, 0).pose
      CarModel.show(app.scene, car, stand, steer = 0, rolled = 0)
      app.scene.move(trim.root, stand)
      val isDark = Street.isDark(app.environment)
      lanterns.factor = if (isDark) 1 else 0
      val eye = new AppEye(app)
      val displays = Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.62)
      () => {
        eye.follow()
        lamps.show(isDark, isBraking = false)
        BenchView(app.look(CarModel.seat(stand), displays))
      }
    })
  }

  private def withPenumbra: AppSettings = AppSettings(light = LightSettings().withFilter(ShadowFilter.Penumbra))

  private val whole: ArraySeq[BenchScene] = ArraySeq(
    road("road-noon", "a cabin, a road and trees of cards on three displays, 7680x1440, by day", BenchSky(height = 0.9, aside = 0.6)),
    road("road-penumbra", "the same with edges of shadows as wide as the sun makes them", BenchSky(height = 0.9, aside = 0.6), withPenumbra),
    road("road-low-penumbra", "the same by a sun 14 degrees high ahead and aside: long shadows of trees and lanterns over the road, soft far from what casts", BenchSky(height = 0.25, aside = 0.8), withPenumbra),
    road("road-moon", "the same by street lamps and headlamps under a full moon", BenchSky(height = -0.5, aside = 0.4, moon = BenchSky.towards(height = 0.5, aside = 0.4 + Math.PI - 0.7))))

  val all: ArraySeq[BenchScene] = whole ++ whole.filter(_.name == "road-noon").map(_.withMeshlets())
}
