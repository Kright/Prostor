package me.kright.prostor.examples.islands

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.light.{Beam, Lamp, LampColor, Lighting, PlacedLamp}
import me.kright.prostor.loading.LoadedModel

import scala.collection.immutable.ArraySeq

/** The lamps of [[PlaneModel]], as real planes have them: red on the left and green on the right, each from straight ahead to 110 degrees aside, white over the rest behind, and a headlight. */
final class PlaneLamps(lights: Lighting, plane: LoadedModel) {
  private val tips = ArraySeq(add("left light", PlaneLamps.left), add("right light", PlaneLamps.right))
  private val tail = add("tail light", PlaneLamps.tail)
  // apart, for a lens with all the light of the beam hides the plane behind its glare
  private val beam = add("beam of the headlight", PlaneLamps.beam)
  private val headlight = add("headlight", PlaneLamps.headlight)

  /** @param night 0 by day, 1 in the dark; the headlight waits for it
   * @param seen  a share, for an eye that is used to the night, to which the others would be suns */
  def show(areOn: Boolean, night: Double, seen: Double, seconds: Double): Unit = {
    val small = if (areOn) (0.3 + night) * seen else 0
    beam.factor = if (areOn) night else 0
    headlight.factor = if (areOn) night * seen else 0
    tail.factor = small
    tips.foreach(_.factor = small * (if ((seconds * 1.1) % 1 < 0.12) 2.5 else 1))
  }

  private def add(node: String, lamp: Lamp): PlacedLamp = lights.add(lamp, plane.root, node, shinesThrough = plane.root)
}


object PlaneLamps {
  val left: Lamp = Lamp(Beam.around(way => 25 * aside(fromNose(way))), LampColor.like(1, 0.03, 0.02), reach = 6)
  val right: Lamp = Lamp(Beam.around(way => 25 * aside(-fromNose(way))), LampColor.like(0.02, 1, 0.12), reach = 6)
  val tail: Lamp = Lamp(Beam.around(way => 3 * MathUtil.smoothStep(106, 114, Math.abs(fromNose(way)))), LampColor.white, reach = 6)
  /** on the ground and on what stands there */
  val beam: Lamp = Lamp(Beam.cone(candela = 100_000, inner = 0.05, outer = 0.26), LampColor.ofKelvin(4300), reach = 320)
  /** to the eye alone: it reaches nothing */
  val headlight: Lamp = Lamp(Beam.around(way => glow(Math.acos(Math.min(way.z, 1)))), LampColor.ofKelvin(4300), reach = 0.3)

  /** @param angle radians from the axis */
  private def glow(angle: Double): Double = 2500 * MathUtil.smoothStep(0.3, 0.1, angle) + 30 * MathUtil.smoothStep(1.3, 0.3, angle)

  /** degrees around the plane, to its left */
  private def fromNose(way: Pga3dVector): Double = Math.toDegrees(Math.atan2(way.x, way.z))

  private def aside(degrees: Double): Double = MathUtil.smoothStep(-8, 0, degrees) * MathUtil.smoothStep(114, 106, degrees)
}
