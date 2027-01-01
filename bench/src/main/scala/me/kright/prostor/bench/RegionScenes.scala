package me.kright.prostor.bench

import me.kright.prostor.engine.AppEye
import me.kright.prostor.examples.HarbourPlan
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneLimits
import me.kright.prostor.scenery.{Scenery, ScenerySky}

import scala.collection.immutable.ArraySeq

/** the village of `sbt harbour`, a region out of lists: no map is read and no server asked. Real towns: `tools/city-pictures` */
object RegionScenes {
  private def harbour(name: String, shows: String, view: String, hour: Double, isTimed: Boolean = false): BenchScene = {
    var sky: ScenerySky | Null = null
    new BenchScene(name, shows, 1280, 720, frames = 12, types = Scenery.types, isTimed = isTimed, sceneLimits = Scenery.limitsWithin(SceneLimits(geometryBytes = 300_000_000, imageBytes = 500_000_000)), environment = _ => {
      sky = new ScenerySky(HarbourPlan.region.middle, hour, cloudCover = 0.25)
      sky.nn.environment
    })((app, _) => {
      val light = sky.nn
      val scenery = new Scenery(app, HarbourPlan.region)
      val eye = new AppEye(app)
      val (from, to) = HarbourPlan.views(view)
      val pose = Placement.looking(from, to).pose
      () => {
        light.follow(eye, scenery)
        val seen = app.look(pose)
        scenery.follow(seen)
        BenchView(seen)
      }
    })
  }

  val all: ArraySeq[BenchScene] = ArraySeq(
    harbour("harbour-far", "a region from afar: hills and streets in their far forms, woods, the sea and the land around it to the horizon, by an evening sun", "far", hour = 17, isTimed = true),
    harbour("harbour-street", "a street of a region at the height of a man: facades, kerbs, setts, benches, who drives and walks", "street", hour = 10.5, isTimed = true),
    harbour("harbour-night", "the quay of a region at night: lit windows, street lamps, what is lit from below, all of it in the water", "near", hour = 22))
}
