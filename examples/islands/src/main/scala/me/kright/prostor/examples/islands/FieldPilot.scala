package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** Takes off from a strip, flies once around it and lands there: it looks where to go, as one does with the mouse, and [[Pilot]] has the stick.
 *
 * @param isOnFinal it is in the air before the strip already */
final class FieldPilot(runway: Runway, isOnFinal: Boolean) {
  /** to the right, over the sea */
  private val corners: ArraySeq[Pga3dPoint] =
    ArraySeq(runway.point(1100, 100, up = 90), runway.point(900, 900, up = 130), runway.point(-2300, 900, up = 130), runway.point(-2700, 850, up = 125))
  private var passed = if (isOnFinal) corners.size else 0
  private var isDown = false
  private var way = runway.ahead

  /** along the way it goes, for a camera: the nose alone goes up for the touch */
  def look: Pga3dVector = Pga3dVector(way.x, -0.02, way.z)

  /** once a step */
  def stick(flight: Flight): Stick = {
    val speed = flight.velocity.norm
    if (passed < corners.size && (corners(passed) - flight.position).norm < 250) passed += 1
    isDown = passed == corners.size && (isDown || flight.isOnWheels)

    if (isDown) {
      // the tail comes down by itself, then it is held there
      along(flight, metres = 80, climb = if (speed < 32) 0.25 else 0.12)
      Pilot.stick(flight, way, throttle = 0).copy(brake = if (speed < 38) 1 else 0)
    } else if (passed == 0) {
      along(flight, metres = 150, climb = 0.13)
      Pilot.stick(flight, way, throttle = 1)
    } else if (passed < corners.size) {
      val toCorner = corners(passed) - flight.position
      turn(flight, toCorner, climb = 0.07 + toCorner.y / toCorner.norm)
      Pilot.stick(flight, way, Math.clamp(0.3 + 0.1 * (62 - speed), 0.0, 1.0))
    } else land(flight, speed)
  }

  private def land(flight: Flight, speed: Double): Stick = {
    val height = flight.position.y - runway.middle.y - FieldPilot.standing
    val left = FieldPilot.touch - runway.length / 2 - runway.placeOf(flight.position).along
    val isFlaring = height < 9
    val falling = if (isFlaring) 0.4 + 0.3 * height else Math.clamp(FieldPilot.slope * speed + 0.15 * (height - FieldPilot.slope * left), 0.0, 7.0)
    val correction = (if (isFlaring) 2.0 else 0.5) * (falling + flight.velocity.y)
    along(flight, metres = 300, climb = FieldPilot.lookOverWay(speed) - (falling + correction) / speed)
    Pilot.stick(flight, way, throttle = if (isFlaring) 0 else Math.clamp(0.2 + 0.1 * (FieldPilot.speed - speed), 0.0, 1.0))
  }

  /** to a point of the middle line so many metres ahead */
  private def along(flight: Flight, metres: Double, climb: Double): Unit = {
    val place = runway.placeOf(flight.position)
    turn(flight, runway.point(place.along + metres + Math.abs(place.aside), 0) - flight.position, climb)
  }

  /** never far aside, for a turn that is not steep
   *
   * @param climb up, for each metre ahead */
  private def turn(flight: Flight, goal: Pga3dVector, climb: Double): Unit = {
    val now = Placement.anglesOf(flight.pose.axisZ).yaw
    val turned = Math.clamp(Math.IEEEremainder(Placement.anglesOf(goal).yaw - now, 2 * Math.PI), -0.3, 0.3)
    way = (Placement.turn(now + turned).axisZ + Pga3dVector(0, climb, 0)).normalizedByNorm
  }
}


object FieldPilot {
  /** m/s, before the strip */
  val speed = 55.0
  /** of the way down, 3.5 degrees */
  val slope = 0.061
  /** metres behind the threshold: where that way ends */
  val touch = 180.0

  /** Radians the look is over the way for the plane to go on evenly: measured in flights after a look that stays. Taken from the attack of the moment it would swing up and down.
   *
   * @param speed m/s */
  def lookOverWay(speed: Double): Double = Math.min(0.33, 703 / (speed * speed) - 0.035)

  /** m, of the middle of the plane over the ground when its wheels touch */
  private val standing = 1.0
}
