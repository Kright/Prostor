package me.kright.prostor.bench

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.AppEye
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.*
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}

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

  val all: ArraySeq[BenchScene] = ArraySeq(
    scene("wood-inside", "from a man's height among trunks and bushes: plants in all their versions, their shadows on each other", x = -300, z = 130, up = 1.8, toX = -400, toZ = 150, toUp = 6),
    scene("wood-edge", "a wood behind a meadow at a low sun: an oak that stands alone, bushes at its edge, the dark behind them", x = 205, z = 300, up = 1.8, toX = 300, toZ = 335, toUp = 5, hour = 17.6),
    scene("wood-from-above", "an island with all its woods from 300 m: far plants as pictures", x = 700, z = 600, up = 300, toX = -300, toZ = -300, toUp = 0),
    scene("wood-far", "trees that end 1 km away, behind them the ground as their crowns, up to rocks and a road", x = 700, z = 600, up = 300, toX = -300, toZ = -300, toUp = 0, look = WoodsLook(end = 1000)),
    scene("wood-belts", "other kinds and lower trees higher up, each belt with its own colour where trees end at 1.5 km", x = 0, z = -900, up = 420, toX = 0, toZ = 600, toUp = 0, hour = 9, look = Mountain.woods.copy(end = 1500), land = Mountain.land),
    scene("wood-from-above-bare", "the same without a tree and a stone, for the price of them", x = 700, z = 600, up = 300, toX = -300, toZ = -300, toUp = 0, look = WoodsLook.none),
    scene("wood-inside-bare", "the ground of `wood-inside` without a tree and a stone", x = -300, z = 130, up = 1.8, toX = -400, toZ = 150, toUp = 6, look = WoodsLook.none),
  )
}
