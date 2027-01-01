package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga2d.Pga2dPoint
import me.kright.gametools.pga2d.geom.Pga2dEdge
import me.kright.gametools.pga3d.Pga3dPoint

/** A place on the ground, metres from the middle of the region, or a way on it: x to the east, z to the south. */
final case class GroundPoint(x: Double, z: Double) derives CanEqual, FlatDoubleSerializer {
  def +(other: GroundPoint): GroundPoint = GroundPoint(x + other.x, z + other.z)

  def -(other: GroundPoint): GroundPoint = GroundPoint(x - other.x, z - other.z)

  def *(factor: Double): GroundPoint = GroundPoint(x * factor, z * factor)

  def length: Double = Math.hypot(x, z)

  /** a quarter turn to the right of who goes this way */
  def right: GroundPoint = GroundPoint(-z, x)

  /** Of two ways: twice the area between them, more than 0 if the other goes to the right of this one. */
  def cross(other: GroundPoint): Double = x * other.z - z * other.x

  /** how far along the straight piece between two others the place nearest to this one is, 0 to 1 */
  def shareOn(from: GroundPoint, to: GroundPoint): Double = {
    val share = Pga2dEdge.getInterpolationFactor(from.flat, to.flat, flat)
    // no number where both ends are one place
    if (share > 0) Math.min(share, 1) else 0
  }

  def nearestOn(from: GroundPoint, to: GroundPoint): GroundPoint = from + (to - from) * shareOn(from, to)

  /** for the shapes of KrightGameTools: its y is our z */
  def flat: Pga2dPoint = Pga2dPoint(x, z)

  def at(y: Double): Pga3dPoint = Pga3dPoint(x, y, z)
}


object GroundPoint {
  /** @param clockwise from the north, radians */
  def ofCompass(clockwise: Double): GroundPoint = GroundPoint(Math.sin(clockwise), -Math.cos(clockwise))
}
