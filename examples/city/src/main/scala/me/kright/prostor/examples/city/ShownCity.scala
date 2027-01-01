package me.kright.prostor.examples.city

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.region.Region
import me.kright.prostor.scenery.{Scenery, SceneryLand, SceneryLayer}
import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq

/** A city that is flown over: its [[Scenery]] and the camera.
 *
 * @param views of this region
 * @param view  as of [[CityOptions]]; null for the flight round it */
final class ShownCity(app: ProstorApp, val name: String, region: Region, val views: CityViews, layers: ArraySeq[SceneryLayer], view: String | Null) extends AutoCloseable {
  val scenery: Scenery = new Scenery(app, region, layers)
  val camera: CityCamera = new CityCamera(if (view == null) views.tour.at(SceneryLand.of(region)) else views.named(view).nn)
  camera.tour = views.tour
  camera.pavements = new PavementFinder(scenery.ground, app.executor)
  if (view == null) camera.beginTour()
  private var seen: Viewpoint | Null = null

  /** Once a frame, before the draw. */
  def follow(): Viewpoint = {
    camera.follow(app.input, scenery.land, seen, app.width, app.height, app.dt)
    val viewpoint = app.look(camera.eye.pose, fovY = ShownCity.fovY).copy(forecast = camera.velocity)
    seen = viewpoint
    scenery.follow(viewpoint)
    viewpoint
  }

  override def close(): Unit = scenery.close()
}


private object ShownCity {
  private inline val fovY = 0.8
}
