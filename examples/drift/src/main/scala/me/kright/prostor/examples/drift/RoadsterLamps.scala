package me.kright.prostor.examples.drift

import me.kright.prostor.examples.street.CarBeams
import me.kright.prostor.light.{Beam, Lamp, LampColor, Lighting, PlacedLamp}
import me.kright.prostor.loading.LoadedModel

import scala.collection.immutable.ArraySeq

/** The lamps of a [[Roadster]], which burn at every hour. The beams light the road and cast shadows, with the light of true ones. All others are there to be seen: a lens with all the light of its beam
 * hides the car behind its glare by night, and one that is right by night is not seen by day, so they give more the more light the eye is used to. */
final class RoadsterLamps(lights: Lighting, car: LoadedModel) {
  private val beams = add(CarBeams.low, "beam_left", "beam_right")
  private val low = add(RoadsterLamps.low, "lamp_left", "lamp_right")
  private val day = add(RoadsterLamps.day, "day_left", "day_right")
  private val fog = add(RoadsterLamps.fog, "fog_left", "fog_right")
  private val markers = add(RoadsterLamps.marker, "marker_fl", "marker_fr", "marker_rl", "marker_rr")
  private val plate = add(RoadsterLamps.plate, "plate_light")
  /** the outer rings of the round lamps glow by night and brighter with the brake, the inner ones with the brake alone */
  private val tails = add(CarBeams.brake, "tail_left", "tail_right")
  private val stops = add(CarBeams.brake, "stop_left", "stop_right", "stop_middle")
  private val reverse = add(RoadsterLamps.reverse, "reverse")
  for (lamp <- low ++ day ++ fog ++ markers ++ plate ++ tails ++ stops ++ reverse) lamp.castsShadow = false

  /** @param exposure of the app, per cd/m²: what the eye is used to */
  def show(exposure: Double, isBraking: Boolean, isGoingBack: Boolean): Unit = {
    val strength = Math.pow(Math.max(1, RoadsterLamps.exposureOfNight / exposure), 0.45)
    for (lamp <- low ++ day ++ fog ++ markers ++ plate) lamp.factor = strength
    tails.foreach(_.factor = strength * (if (isBraking) RoadsterLamps.braking else RoadsterLamps.calm))
    stops.foreach(_.factor = if (isBraking) strength * RoadsterLamps.braking else 0)
    reverse.foreach(_.factor = if (isGoingBack) strength else 0)
  }

  private def add(lamp: Lamp, nodes: String*): ArraySeq[PlacedLamp] = nodes.map(lights.add(lamp, car.root, _, shinesThrough = car.root)).to(ArraySeq)
}


private object RoadsterLamps {
  private inline val exposureOfNight = 2.4
  /** of the light of [[CarBeams.brake]], by night */
  private inline val braking = 0.4
  private inline val calm = 0.09
  private val low = seen(candela = 35, LampColor.ofKelvin(4300))
  private val day = seen(candela = 25, LampColor.ofKelvin(5500))
  private val fog = seen(candela = 2, LampColor.ofKelvin(5500))
  private val marker = seen(candela = 0.7, LampColor.like(1, 0.3, 0))
  private val reverse = seen(candela = 40, LampColor.ofKelvin(4300), reach = 12)
  private val plate = Lamp(Beam.cone(candela = 0.25, inner = 0.5, outer = 1.3), LampColor.ofKelvin(4300), reach = 0.4)

  /** wide, and nothing backwards
   *
   * @param reach so short that it lights nothing: it is to the eye alone */
  private def seen(candela: Double, color: LampColor, reach: Double = 0.3): Lamp = Lamp(Beam.around(way => candela * CarBeams.smooth(way.z / 0.5)), color, reach)
}
