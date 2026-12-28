package me.kright.prostor.examples.islands

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** Where the parts of the plane are for what its pilot asks: the pose of its mesh, one place a [[PlaneBone]]. */
final class PlaneBones {
  val places: FlatArray[Placement] = FlatArray.from(ArraySeq.fill(PlaneBone.values.length)(Placement.id))

  /** @param propeller radians, clockwise to the pilot
   *  @param load      what the wings bear, in weights of the plane: 1 in level flight */
  def set(stick: Stick, propeller: Double, load: Double): Unit = {
    // a real plane has its aileron go up on the side that shall go down
    val rolled = PlaneBones.aileronMost * stick.roll
    val raised = PlaneBones.wingBend * load
    put(PlaneBone.Propeller, PlaneBones.shaft.turned(propeller))
    put(PlaneBone.LeftElevator, PlaneBones.leftElevator.turned(PlaneBones.elevatorMost * stick.pitch))
    put(PlaneBone.RightElevator, PlaneBones.rightElevator.turned(PlaneBones.elevatorMost * stick.pitch))
    put(PlaneBone.Rudder, PlaneBones.rudder.turned(PlaneBones.rudderMost * stick.yaw))
    putWing(PlaneBones.wingRoot.turned(raised), PlaneBones.leftAileron.turned(-rolled), PlaneBone.LeftWing, PlaneBone.LeftAileron, PlaneBone.LeftAileronOfWing)
    putWing(PlaneBones.wingRoot.turned(-raised), PlaneBones.rightAileron.turned(rolled), PlaneBone.RightWing, PlaneBone.RightAileron, PlaneBone.RightAileronOfWing)
  }

  /** @param steered radians of the wheel at the tail, to the left */
  def setWheels(gear: Undercarriage, steered: Double): Unit = {
    def goingIn(way: Pga3dVector, wheel: Wheel): Placement = {
      val move = way * (wheel.pressed / way.y)
      Placement.at(move.x, move.y, move.z)
    }

    for ((side, wheel, leg, ofWheel) <- PlaneBones.mainWheels(gear)) {
      val in = goingIn(PlaneShape.legTop(side) - PlaneShape.hub(side), wheel)
      put(leg, in)
      put(ofWheel, in * PlaneBones.axle(wheel).turned(wheel.turned))
    }
    val tail = goingIn(Pga3dVector(0, 1, 0), gear.tail) * PlaneBones.pivot.turned(steered)
    put(PlaneBone.TailLeg, tail)
    put(PlaneBone.TailWheel, tail * PlaneBones.axle(gear.tail).turned(gear.tail.turned))
  }

  private def putWing(wing: Placement, aileron: Placement, ofWing: PlaneBone, ofAileron: PlaneBone, ofBoth: PlaneBone): Unit = {
    put(ofWing, wing)
    put(ofAileron, aileron)
    put(ofBoth, wing * aileron)
  }

  private def put(bone: PlaneBone, place: Placement): Unit = places(bone.ordinal) = place
}


object PlaneBones {
  private val aileronMost = Math.toRadians(20)
  private val elevatorMost = Math.toRadians(25)
  private val rudderMost = Math.toRadians(25)
  /** radians a weight of the plane, at the tip: 1.5 cm there in level flight */
  private val wingBend = 0.015 / PlaneShape.span

  // from the right to the left and from below up: so the back of what turns by more than 0 goes up, or to the right
  private val rightAileron = Hinge(PlaneShape.wing(-PlaneShape.aileron.to).hinge, PlaneShape.wing(-PlaneShape.aileron.from).hinge)
  private val leftAileron = Hinge(PlaneShape.wing(PlaneShape.aileron.from).hinge, PlaneShape.wing(PlaneShape.aileron.to).hinge)
  private val rightElevator = Hinge(PlaneShape.tail(-PlaneShape.elevator.to).hinge, PlaneShape.tail(-PlaneShape.elevator.from).hinge)
  private val leftElevator = Hinge(PlaneShape.tail(PlaneShape.elevator.from).hinge, PlaneShape.tail(PlaneShape.elevator.to).hinge)
  private val rudder = Hinge(PlaneShape.fin(PlaneShape.rudder.from).hinge, PlaneShape.fin(PlaneShape.rudder.to).hinge)
  private val shaft = Hinge(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 1))
  private val pivot = Hinge(PlaneShape.tailHub, PlaneShape.tailHub + Pga3dVector(0, 1, 0))
  private val wingRoot = Hinge(Pga3dPoint(0, -0.28, 0), Pga3dPoint(0, -0.28, 1))

  /** about it a wheel that rolls ahead turns by more than 0 */
  private def axle(wheel: Wheel): Hinge = Hinge(wheel.hub, wheel.hub + Pga3dVector(1, 0, 0))

  private def mainWheels(gear: Undercarriage): ArraySeq[(side: Int, wheel: Wheel, leg: PlaneBone, ofWheel: PlaneBone)] =
    ArraySeq((side = 1, wheel = gear.left, leg = PlaneBone.LeftLeg, ofWheel = PlaneBone.LeftWheel), (side = -1, wheel = gear.right, leg = PlaneBone.RightLeg, ofWheel = PlaneBone.RightWheel))

  /** how much of a vertex of a wing, or of an aileron, goes with the bent wing and not with the one at rest: so its length is a parabola */
  def shareOfBent(x: Double): Double = Math.min(1, Math.abs(x) / PlaneShape.span)
}
