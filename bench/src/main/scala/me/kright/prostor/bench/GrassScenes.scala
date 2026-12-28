package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.AppEye
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.{Grass, GrassLook, Ground, Land, Lands, Road, Wind}
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}

import scala.collection.immutable.ArraySeq

/** the grass of `prostor-nature` on its ground */
object GrassScenes {
  private val valley = Land(Lands.island(half = 2500, high = 480, seed = 7), water = 0, cover = (_, _) => 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true), Road.dirt(Array(Pga3dPoint(205, 0, 230), Pga3dPoint(150, 0, 330), Pga3dPoint(30, 0, 420))))

  private def scene(name: String, shows: String, look: GrassLook, solarHour: Double, stand: Placement): BenchScene =
    new BenchScene(name, shows, 1280, 720, types = Ground.types ++ Grass.types, isTimed = true,
      environment = _ => new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour), clouds = Clouds(cover = 0.25)))((app, _) => {
      val eye = new AppEye(app)
      val ground = new Ground(app, valley)
      val grass = new Grass(app, ground.windows, new Wind(app), look)
      () => {
        eye.follow()
        val view = app.look(stand.pose)
        ground.follow(view)
        grass.follow(view)
        BenchView(view)
      }
    })

  private val besideRoad = Placement.at(205, valley.height(205, 270) + 1.7, 270, yaw = -1.5, pitch = -0.05)
  private val onDirt = {
    val road = valley.roadLines(1)
    Placement.looking(road.point(110) + Pga3dVector(0, 1.4, 0), road.point(140) + Pga3dVector(0, 0.6, 0))
  }

  val all: ArraySeq[BenchScene] = ArraySeq(
    scene("grass-meadow", "blades and flowers from a man's height beside a road, by day", GrassLook(), solarHour = 14.5, besideRoad),
    scene("grass-cards", "the same meadow as cards", GrassLook(isCards = true), solarHour = 14.5, besideRoad),
    scene("grass-low-sun", "a dirt road through a meadow against a low sun", GrassLook(), solarHour = 17.2, onDirt),
  )
}
