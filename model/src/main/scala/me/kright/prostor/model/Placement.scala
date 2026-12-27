package me.kright.prostor.model

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.flatarray.{FlatArray, FlatDoubleSerializer}
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dEulerYXZ, Pga3dMatrix4d, Pga3dSphere}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}

import scala.annotation.targetName

/** Scales by `scale`, then moves by `pose`, a normalized motor. */
final case class Placement(pose: Pga3dMotor, scale: Double = 1.0) derives CanEqual, FlatDoubleSerializer {
  // not `require`: its message holds this object, and once it was refused anywhere in the program HotSpot allocates each placement
  if (!(scale > 0)) Placement.refuse(scale)

  def apply(point: Pga3dPoint): Pga3dPoint =
    pose.origin + pose.sandwich(point.toVectorUnsafe * scale)

  /** around a box that stands here */
  def around(box: Pga3dAABB): Pga3dAABB = Pga3dAABB(box.vertices.map(apply))

  def around(ball: Pga3dSphere): Pga3dSphere = Pga3dSphere(apply(ball.center), scale * ball.r)

  /** First `child`, then this one: a child of a node in the space of the node's parent.
   *
   * Not the product of the motors: with 478 bytes of code HotSpot never inlines it, and each call would allocate. */
  @targetName("times")
  def *(child: Placement): Placement = {
    val origin = this(child.pose.origin)
    val rotor = pose.bulk.geometric(child.pose.bulk)
    Placement(Pga3dTranslator.addVector(origin.toVectorUnsafe).geometric(rotor), scale * child.scale)
  }

  /** `==` that makes no objects of what is compared */
  inline def isSame(other: Placement): Boolean = {
    val (a, b) = (pose, other.pose)
    a.s == b.s && a.wx == b.wx && a.wy == b.wy && a.wz == b.wz && a.xy == b.xy && a.xz == b.xz && a.yz == b.yz && a.i == b.i && scale == other.scale
  }

  /** Back from [[Placement.turn]]: the pitch within ±π / 2, the others within ±π. What looks straight up or down has no bank, all of it is yaw. */
  def angles: (yaw: Double, pitch: Double, bank: Double) = {
    val turns = Pga3dEulerYXZ(pose.bulk)
    (yaw = -turns.y, pitch = -turns.x, bank = turns.z)
  }

  def toMatrix: ArrayView2dFlat[Double] =
    Pga3dMatrix4d.fromFrame(pose.origin, pose.axisX * scale, pose.axisY * scale, pose.axisZ * scale)
}

object Placement {
  given CanEqual[FlatArray[Placement] | Null, Null] = CanEqual.derived

  val id: Placement = Placement(Pga3dMotor.id)

  /** around nothing: its union with a box is that box */
  private[prostor] val noBox: Pga3dAABB = {
    val most = Double.PositiveInfinity
    Pga3dAABB(min = Pga3dPoint(most, most, most), max = Pga3dPoint(-most, -most, -most))
  }

  /** What stands, or flies. Angles as of [[turn]]; `.pose` is a camera for `app.look`. */
  def at(x: Double, y: Double, z: Double, yaw: Double = 0, scale: Double = 1, pitch: Double = 0, bank: Double = 0): Placement =
    Placement(Pga3dTranslator.addVector(Pga3dVector(x, y, z)).geometric(turn(yaw, pitch, bank)), scale)

  /** at `from`, its +z towards `to`: a camera behind a car, a searchlight, a gun
   *
   * @param bank as of [[turn]] */
  def looking(from: Pga3dPoint, to: Pga3dPoint, bank: Double = 0): Placement = {
    val (yaw, pitch) = anglesOf(to - from)
    at(from.x, from.y, from.z, yaw = yaw, pitch = pitch, bank = bank)
  }

  /** Of what looks along +z with y up, so its right hand is -x: first the bank, then the pitch, then the yaw, as a pilot names them. Radians.
   *
   * @param yaw   to the right
   * @param pitch nose up
   * @param bank  the right side down */
  def turn(yaw: Double, pitch: Double = 0, bank: Double = 0): Pga3dRotor = Pga3dEulerYXZ(y = -yaw, x = -pitch, z = bank).toRotor

  /** of what looks along `way`, of any length, as of [[turn]] */
  def anglesOf(way: Pga3dVector): (yaw: Double, pitch: Double) =
    (yaw = Math.atan2(-way.x, way.z), pitch = Math.atan2(way.y, Math.hypot(way.x, way.z)))

  private def refuse(scale: Double): Nothing = {
    throw new IllegalArgumentException(s"the scale of a placement is $scale, not above 0")
  }
}
