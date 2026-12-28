package me.kright.prostor.examples.landscape

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** two of a car, under the eye and ahead */
final class Headlamps(app: ProstorApp, var areOn: Boolean) {
  private val beam = Beam.picture(way => Headlamps.candela(way), width = 1.4, height = 0.68, columns = 512)
  private val lamps = ArraySeq(-0.65, 0.65).map(aside => aside -> app.lights.add(Lamp(beam, LampColor.ofKelvin(4300), reach = 120), Placement.id))

  def follow(camera: FlyingCamera): Unit = {
    for ((aside, lamp) <- lamps) {
      lamp.factor = if (areOn) 1 else 0
      val place = camera.position + camera.right * aside + Pga3dVector(0, -0.6, 0)
      lamp.place = Placement.at(place.x, place.y, place.z, yaw = camera.yaw)
    }
  }
}


object Headlamps {
  /** a low beam: brightest just under a line, wide beside the road */
  private def candela(way: Pga3dVector): Double = {
    val aside = way.x / way.z
    val under = -0.01 - way.y / way.z
    val ahead = 14_000 * Math.exp(-Math.pow(aside / 0.2, 2) - Math.max(under, 0) / 0.018)
    val around = 450 * Math.exp(-Math.pow(aside / 0.55, 2) - Math.max(under, 0) / 0.12)
    60 * Math.exp(-Math.pow(aside / 0.5, 2)) + Math.clamp(under / 0.012, 0.0, 1.0) * (ahead + around)
  }
}
