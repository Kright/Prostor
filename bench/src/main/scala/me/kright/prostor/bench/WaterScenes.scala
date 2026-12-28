package me.kright.prostor.bench

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.AppEye
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.*
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}

import scala.collection.immutable.ArraySeq

/** the water of `prostor-nature` at the shores of an island with its woods */
object WaterScenes {
  private val island = Land(Lands.island(half = 2500, high = 480, seed = 7), water = 0)
  private val lake = Land((x, z) => Lands.hills(high = 30, seed = 3)(x, z) - 14, water = 0)

  /** @param up metres over the water */
  private def scene(name: String, shows: String, x: Double, z: Double, up: Double, toX: Double, toZ: Double, toUp: Double, hour: Double = 10, land: Land = island, look: WaterLook = WaterLook(), wind: Double = 3): BenchScene =
    new BenchScene(name, shows, 1280, 720, types = Ground.types ++ Grass.types ++ Woods.types ++ Stones.types ++ Water.types, isTimed = true,
      environment = _ => new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = hour), clouds = Clouds(cover = 0.25)))((app, _) => {
      val eye = new AppEye(app)
      val ground = new Ground(app, land)
      val blowing = new Wind(app, x = wind, z = wind / 2)
      val grass = new Grass(app, ground.windows, blowing)
      val woods = new Woods(app, land, startWind = blowing, ground = ground.windows)
      val stones = new Stones(app, land, ground = ground.windows)
      val water = new Water(app, ground.windows, blowing, look)
      val stand = Placement.looking(Pga3dPoint(x, land.water + up, z), Pga3dPoint(toX, land.water + toUp, toZ)).pose
      () => {
        eye.follow()
        val view = app.look(stand)
        ground.follow(view)
        grass.follow(view)
        woods.follow(view)
        stones.follow(view)
        water.follow(view)
        BenchView(view)
      }
    })

  val all: ArraySeq[BenchScene] = ArraySeq(
    scene("water-shore", "a beach from the water: the swash, foam, the bottom through the shallows, trees and rocks in the waves", x = 2100, z = -20, up = 1.8, toX = 2060, toZ = 90, toUp = -8),
    scene("water-shore-of-sky", "the same without the shore in the water, for the price of that", x = 2100, z = -20, up = 1.8, toX = 2060, toZ = 90, toUp = -8, look = WaterLook(mirror = 0)),
    scene("water-far", "a sea from 300 m to a low sun and the horizon: nothing repeats, nothing has an edge", x = -2150, z = 0, up = 300, toX = -3000, toZ = 0, toUp = 0, hour = 17.4),
    scene("water-still", "a lake among hills without a wind: the mirror itself", x = 345, z = 120, up = 1.8, toX = 240, toZ = 80, toUp = 0, land = lake, look = WaterLook.pond, wind = 0.6),
  )
}
