package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.{GroundPoint, Region}
import me.kright.prostor.scenery.{Scenery, SceneryLayer}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Any place of the Earth, two kilometres of it: `sbt "fly 50.0865,14.4114"`. The first time its map is fetched from OpenStreetMap, which takes half a minute and is told. */
@main def fly(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val region = OsmRegion.open(Place.read(own.headOption.getOrElse("prague")), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
  Using.resource(Scenery.app("Fly", 1280, 720, run))(app => playRegion(app, region, SceneryLayer.usual(region)))
}

def playRegion(app: ProstorApp, region: Region, layers: ArraySeq[SceneryLayer], sight: GroundPoint = GroundPoint(0, 0)): Unit = {
  val scenery = new Scenery(app, region, layers)
  val ground = scenery.land.height(sight.x, sight.z)
  val camera = new FlyingCamera(Pga3dPoint(sight.x, ground + 150, sight.z + 600), speed = 60)      // south of what is to be seen
  camera.lookAt(Pga3dPoint(sight.x, ground, sight.z))
  val eye = new AppEye(app)
  while (app.nextFrame()) {
    eye.follow()
    camera.fly(app.input, app.dt)
    val view = app.look(camera.pose)
    scenery.follow(view)
    if (!scenery.isReady) app.text.line(f"${100 * scenery.share}%.0f %%", y = 0.93)
    app.draw(view)
  }
}
