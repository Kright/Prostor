package me.kright.prostor.bench

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.Exposure
import me.kright.prostor.scene.{MirrorsByRays, SceneView}
import me.kright.prostor.sky.EarthSky

import scala.collection.immutable.ArraySeq

/** the car on the street of the examples, whose paint, glass and mirrors mirror the street by rays */
object RayScenes {
  private def day: EarthSky = BenchSky(height = 0.6, aside = 1.0)

  private def night: EarthSky = BenchSky(height = -0.5, aside = 0.4)

  private def street(name: String, shows: String, sky: => EarthSky, ev100: Double, isTimed: Boolean, fovY: Double = 1.0)
                    (change: ProstorApp => Unit, look: DrivenStreet => Pga3dMotor): BenchScene = {
    new BenchScene(name, shows, width = 1280, height = 800, hasRays = true, isTimed = isTimed, environment = _ => sky)((app, _) => {
      val street = new DrivenStreet(app)
      app.exposure = Exposure.ofEv100(ev100)
      change(app)
      () => {
        street.drive()
        BenchView(app.look(look(street), fovY))
      }
    })
  }

  private def viewed(name: String, view: SceneView): BenchScene =
    street(name, s"${view.title}, in place of light", day, ev100 = 14, isTimed = false)(_.view = view, _.beside)

  val all: ArraySeq[BenchScene] = ArraySeq(
    street("rays-day", "houses, trees and shadows of the sun in the side of a car", day, ev100 = 14, isTimed = true)(_ => (), _.beside),
    street("rays-night", "lanterns and what they light in the side of a car, their lenses in its glass", night, ev100 = 2, isTimed = true)(_ => (), _.beside),
    street("rays-mirror", "the mirrors of the car without a picture of a camera, two of them bent", day, ev100 = 14, isTimed = false, fovY = 1.3)(_.scene.mirrors.choice = MirrorsByRays, _.seat),
    viewed("rays-view-count", SceneView.Rays),
    viewed("rays-view-light", SceneView.RayLight))
}
