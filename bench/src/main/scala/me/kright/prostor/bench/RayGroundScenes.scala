package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.examples.street.CarModel
import me.kright.prostor.model.{LinearColor, Material, Placement}
import me.kright.prostor.nature.*
import me.kright.prostor.raytracing.RayMaterial
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}
import me.kright.prostor.view.{Displays, Exposure}

import scala.collection.immutable.ArraySeq

/** A polished car on a land of `prostor-nature`, and what its doors mirror of the ground. */
object RayGroundScenes {
  private val valley = Land(Lands.island(half = 2500, high = 480, seed = 7), water = 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true))
  private val line = valley.roadLines(0)
  /** dark and metallic: most of what it shows is what it mirrors */
  private val lacquer = RayMaterial(Material("paint", baseColor = LinearColor(0.35, 0.37, 0.4), metallic = 1, roughness = 0.06))

  /** @param along metres of the road, `aside` from its middle to the left
   *  @param isWide on three displays, and it goes to and fro over 40 m by a metre a frame */
  private def scene(name: String, shows: String, along: Double, aside: Double, isSeen: Boolean, isWide: Boolean = false): BenchScene =
    new BenchScene(name, shows, width = if (isWide) 7680 else 1280, height = if (isWide) 1440 else 800, displays = if (isWide) 3 else 1, types = Nature.types, hasRays = true, isTimed = isWide, isUsual = isSeen,
      environment = _ => new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 10), clouds = Clouds(cover = 0.25)))((app, _) => {
      app.exposure = Exposure.ofEv100(13)
      val nature = new Nature(app, valley, NatureLook(ground = GroundLook(isSeenByRays = isSeen)))
      val car = app.build("car")(CarModel())
      app.scene.change(car.model.nn.material("paint"), lacquer)
      var frame = 0
      () => {
        val place = line.place(along + (if (isWide) Math.abs(frame % 80 - 40) else 0), aside).pose
        frame += 1
        val pose = Placement.looking(at(place.origin), at(place.origin + place.axisZ)).pose
        CarModel.show(app.scene, car, pose, steer = 0, rolled = 0)
        val from = pose.origin + pose.axisX * 4.2 + pose.axisZ * 1.5 + Pga3dVector(0, 1.25, 0)
        val stand = Placement.looking(from, pose.origin + Pga3dVector(0, 0.6, 0)).pose
        val view = if (isWide) app.look(stand, Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.62)) else app.look(stand, fovY = 0.75)
        nature.follow(view)
        BenchView(view)
      }
    })

  private def at(place: Pga3dPoint): Pga3dPoint = Pga3dPoint(place.x, valley.height(place.x, place.z), place.z)

  val all: ArraySeq[BenchScene] = ArraySeq(
    scene("ray-ground-wood", "a car by a road in a wood, whose doors mirror the ground beside it", along = 2840, aside = 1.6, isSeen = true),
    scene("ray-ground-wood-none", "the same without the ground for rays", along = 2840, aside = 1.6, isSeen = false),
    scene("ray-ground-meadow", "the same car on a meadow", along = 240, aside = 9, isSeen = true),
    scene("ray-ground-meadow-none", "the same without the ground for rays", along = 240, aside = 9, isSeen = false),
    scene("ray-ground-wide", "the car in the wood on three displays, 7680x1440, to and fro at 60 m/s: the meshes go on in every fourth frame", along = 2840, aside = 1.6, isSeen = true, isWide = true))
}
