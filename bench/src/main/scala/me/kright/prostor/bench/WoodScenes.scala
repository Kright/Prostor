package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.AppEye
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.*
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}
import me.kright.prostor.view.{Displays, Exposure}

import scala.collection.immutable.ArraySeq

/** the woods and stones of `prostor-nature` on its ground */
object WoodScenes {
  private val valley = Land(Lands.island(half = 2500, high = 480, seed = 7), water = 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true))

  /** @param up metres over the ground */
  private def scene(name: String, shows: String, x: Double, z: Double, up: Double, toX: Double, toZ: Double, toUp: Double, hour: Double = 10, look: WoodsLook = WoodsLook(), land: Land = valley): BenchScene =
    new BenchScene(name, shows, 1280, 720, types = Ground.types ++ Woods.types ++ Stones.types, isTimed = true,
      environment = _ => new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = hour), clouds = Clouds(cover = 0.25)))((app, _) => {
      val eye = new AppEye(app)
      val ground = new Ground(app, land)
      val woods = new Woods(app, land, look, ground = ground.windows)
      val stones = new Stones(app, land, if (look == WoodsLook.none) StonesLook.none else StonesLook(), ground = ground.windows)
      val stand = Placement.looking(Pga3dPoint(x, land.height(x, z) + up, z), Pga3dPoint(toX, land.height(toX, toZ) + toUp, toZ)).pose
      () => {
        eye.follow()
        val view = app.look(stand)
        ground.follow(view)
        woods.follow(view)
        stones.follow(view)
        BenchView(view)
      }
    })

  /** a road through a wood, bushes up to its banks */
  private val roadside = Land(Lands.hills(high = 40, seed = 3), cover = (_, _) => 0.6)
    .withRoads(Road.asphalt(Array(Pga3dPoint(0, 0, -300), Pga3dPoint(12, 0, -100), Pga3dPoint(-8, 0, 60), Pga3dPoint(25, 0, 260), Pga3dPoint(-10, 0, 500))))

  /** The maps of both lamps are drawn in each frame, for the car trembles. */
  private val headlamps = new BenchScene("wood-headlamps", "from the seat of a car on a road through a wood at night, lit by its headlamps alone, on three displays: bushes and boughs in all their versions, and their shadows", width = 7680, height = 1440, displays = 3,
    types = Ground.types ++ Woods.types, isTimed = true, environment = _ => BenchSky(height = -0.5, aside = 0.4))((app, _) => {
    val ground = new Ground(app, roadside)
    val woods = new Woods(app, roadside, ground = ground.windows)
    val line = roadside.roadLines(0)
    val place = line.nearest(0, 0)
    val from = line.point(place)
    val stand = Placement.looking(Pga3dPoint(from.x - 1.7, from.y, from.z), line.point(line.nearest(0, 20)) - Pga3dVector(1.7, 0, 0)).pose
    val car = app.scene.add(Placement(stand), "car")
    for (side <- ArraySeq(-0.6, 0.6)) app.lights.add(Lamp(Beam.cone(candela = 30_000, inner = 0.2, outer = 0.75), LampColor.ofKelvin(4300), reach = 170), app.scene.add(Placement.at(side, 0.65, 2), "lamp", car))
    app.exposure = Exposure.ofEv100(2)
    val displays = Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.728)
    () => {
      app.scene.move(car, Placement(Pga3dTranslator.addVector(Pga3dVector(0, 0.002 * (app.frameNumber % 2), 0)).geometric(stand)))
      val view = app.look(stand.geometric(Pga3dTranslator.addVector(Pga3dVector(0.35, 1.65, 0))), displays)
      ground.follow(view)
      woods.follow(view)
      BenchView(view)
    }
  })

  val all: ArraySeq[BenchScene] = ArraySeq(
    headlamps,
    scene("wood-inside", "from a man's height among trunks and bushes: plants in all their versions, their shadows on each other", x = -300, z = 130, up = 1.8, toX = -400, toZ = 150, toUp = 6),
    scene("wood-edge", "a wood behind a meadow at a low sun: an oak that stands alone, bushes at its edge, the dark behind them", x = 205, z = 300, up = 1.8, toX = 300, toZ = 335, toUp = 5, hour = 17.6),
    scene("wood-from-above", "an island with all its woods from 300 m: far plants as pictures", x = 700, z = 600, up = 300, toX = -300, toZ = -300, toUp = 0),
    scene("wood-far", "trees that end 1 km away, behind them the ground as their crowns, up to rocks and a road", x = 700, z = 600, up = 300, toX = -300, toZ = -300, toUp = 0, look = WoodsLook(end = 1000)),
    scene("wood-belts", "other kinds and lower trees higher up, each belt with its own colour where trees end at 1.5 km", x = 0, z = -900, up = 420, toX = 0, toZ = 600, toUp = 0, hour = 9, look = Mountain.woods.copy(end = 1500), land = Mountain.land),
    scene("wood-from-above-bare", "the same without a tree and a stone, for the price of them", x = 700, z = 600, up = 300, toX = -300, toZ = -300, toUp = 0, look = WoodsLook.none),
    scene("wood-inside-bare", "the ground of `wood-inside` without a tree and a stone", x = -300, z = 130, up = 1.8, toX = -400, toZ = 150, toUp = 6, look = WoodsLook.none),
  )
}
