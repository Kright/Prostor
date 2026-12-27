package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement
import org.scalatest.funsuite.AnyFunSuite

/** the left is +x, up is +y, the nose is along +z */
class PlaneBonesSuite extends AnyFunSuite {
  private val bones = new PlaneBones
  private val hinged = Seq(
    (PlaneBone.LeftAileron, PlaneShape.wing(PlaneShape.aileron.from), PlaneShape.wing(PlaneShape.aileron.to)),
    (PlaneBone.RightAileron, PlaneShape.wing(-PlaneShape.aileron.from), PlaneShape.wing(-PlaneShape.aileron.to)),
    (PlaneBone.LeftElevator, PlaneShape.tail(PlaneShape.elevator.from), PlaneShape.tail(PlaneShape.elevator.to)),
    (PlaneBone.RightElevator, PlaneShape.tail(-PlaneShape.elevator.from), PlaneShape.tail(-PlaneShape.elevator.to)),
    (PlaneBone.Rudder, PlaneShape.fin(PlaneShape.rudder.from), PlaneShape.fin(PlaneShape.rudder.to)))

  private def set(pitch: Double = 0, roll: Double = 0, yaw: Double = 0, propeller: Double = 0, load: Double = 0): Unit =
    bones.set(Stick(pitch, roll, yaw, throttle = 1), propeller, load)

  private def place(bone: PlaneBone): Placement = bones.places(bone.ordinal)

  /** how far the edge at the back goes */
  private def edgeMove(bone: PlaneBone): Pga3dVector = {
    val (_, section, _) = hinged.find(_._1 == bone).get
    val edge = section.whole(5)
    place(bone)(edge) - edge
  }

  private def isNear(a: Pga3dPoint, b: Pga3dPoint, within: Double = 1e-12): Boolean = (a - b).norm < within

  test("at rest every bone is where the plane was modelled, and a wing that bears nothing is straight") {
    set()
    for (bone <- PlaneBone.values; point <- Seq(Pga3dPoint(0, 0, 0), Pga3dPoint(3, 1, -2))) assert(isNear(place(bone)(point), point), bone)
  }

  test("each surface goes to the side of a real plane") {
    set(roll = 1)
    assert(edgeMove(PlaneBone.RightAileron).y > 0.1 && edgeMove(PlaneBone.LeftAileron).y < -0.1)
    set(pitch = 1)
    assert(edgeMove(PlaneBone.RightElevator).y > 0.1 && edgeMove(PlaneBone.LeftElevator).y > 0.1)
    set(yaw = 1)
    assert(edgeMove(PlaneBone.Rudder).x < -0.1)
  }

  test("each turns about its own hinge line, by its angle and no other, and nothing else moves") {
    val of = Map(PlaneBone.LeftAileron -> 20, PlaneBone.RightAileron -> 20, PlaneBone.LeftElevator -> 25, PlaneBone.RightElevator -> 25, PlaneBone.Rudder -> 25)
    for ((pitch, roll, yaw) <- Seq((1.0, 1.0, 1.0), (-1.0, -1.0, -1.0), (0.5, -0.5, 0.5))) {
      set(pitch, roll, yaw)
      for ((bone, from, to) <- hinged) {
        assert(isNear(place(bone)(from.hinge), from.hinge) && isNear(place(bone)(to.hinge), to.hinge), bone)
        val along = (to.hinge - from.hinge).normalizedByNorm
        val arm = from.whole(5) - from.hinge
        val across = arm - along * (arm.x * along.x + arm.y * along.y + arm.z * along.z)
        val turned = place(bone).pose.sandwich(across)
        val cos = (across.x * turned.x + across.y * turned.y + across.z * turned.z) / (across.norm * turned.norm)
        assert(Math.abs(Math.toDegrees(Math.acos(cos)) - of(bone) * Math.abs(pitch)) < 1e-6, bone)
      }
      assert(isNear(place(PlaneBone.Body)(Pga3dPoint(1, 2, 3)), Pga3dPoint(1, 2, 3)))
    }
  }

  test("no gap is seen at a hinge: turned as far as it goes, what moves begins inside of what is fixed on both sides") {
    for (pitch <- Seq(-1.0, -0.3, 0.0, 0.6, 1.0)) {
      set(pitch, roll = pitch, yaw = pitch)
      for ((bone, section, _) <- hinged) {
        val up = section.up
        def height(point: Pga3dPoint): Double = { val a = point - section.hinge; a.x * up.x + a.y * up.y + a.z * up.z }
        val moved = section.moving.map(place(bone)(_))
        val radius = 0.35 * section.thickness
        // as high as the cut at its place: the round part of whatever turn reaches the sides there
        val atCut = moved.sliding(2).collect { case Seq(a, b) if (a.z - section.hinge.z) * (b.z - section.hinge.z) <= 0 && a != b =>
          val share = (section.hinge.z - a.z) / (b.z - a.z)
          height(a) + (height(b) - height(a)) * share
        }.toSeq
        assert(atCut.max > 0.9 * radius && atCut.min < -0.9 * radius, s"$bone at $pitch: $atCut of $radius")
      }
    }
  }

  test("the propeller turns clockwise to the pilot, and so did the node") {
    for (angle <- Seq(0.3, 41.0)) {
      set(propeller = angle)
      val node = Placement.at(0, 0, 2.62, bank = angle)
      for (point <- Seq(Pga3dPoint(0.98, 0, 0), Pga3dPoint(0.1, 0.3, 0.02))) {
        assert(isNear(place(PlaneBone.Propeller)(point + Pga3dVector(0, 0, 2.62)), node(point), 1e-9))
      }
    }
  }

  test("wings are bent up by their load, the farther out the more, and an aileron stays in its wing") {
    def bent(x: Double, rest: PlaneBone, wing: PlaneBone)(point: Pga3dPoint): Pga3dPoint = {
      val share = PlaneBones.shareOfBent(x)
      place(rest)(point) + (place(wing)(point) - place(rest)(point)) * share
    }

    set(roll = 1, load = 1)
    val rises = for (x <- Seq(1.0, 2.4, PlaneShape.span)) yield {
      val point = PlaneShape.wing(x).at
      val rise = bent(x, PlaneBone.Body, PlaneBone.LeftWing)(point).y - point.y
      val right = PlaneShape.wing(-x).at
      assert(Math.abs(bent(-x, PlaneBone.Body, PlaneBone.RightWing)(right).y - right.y - rise) < 1e-12)
      rise
    }
    assert(Math.abs(rises(2) - 0.015) < 1e-4 && Math.abs(rises(1) - rises(2) / 4) < 1e-4 && rises(0) < rises(1))
    for ((side, wing, aileron, both) <- Seq((1, PlaneBone.LeftWing, PlaneBone.LeftAileron, PlaneBone.LeftAileronOfWing),
      (-1, PlaneBone.RightWing, PlaneBone.RightAileron, PlaneBone.RightAileronOfWing)); x <- Seq(PlaneShape.aileron.from, PlaneShape.aileron.to)) {
      val hinge = PlaneShape.wing(side * x).hinge
      assert(isNear(bent(x, aileron, both)(hinge), bent(x, PlaneBone.Body, wing)(hinge)))
    }
  }

  test("what follows the stick is as far after one long frame as after many short ones, and never beyond it") {
    val asked = Stick(1, -1, 0.5, 1)
    val once = Stick.rest.approaching(asked, dt = 0.1)
    val many = (0 until 10).foldLeft(Stick.rest)((now, _) => now.approaching(asked, dt = 0.01))
    assert(Math.abs(once.pitch - many.pitch) < 1e-12 && Math.abs(once.roll - many.roll) < 1e-12)
    assert(once.pitch > 0.7 && once.pitch < 1 && Math.abs(Stick.rest.approaching(asked, dt = 10).roll + 1) < 1e-12)
  }
}
