package me.kright.prostor.examples.city

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement

/** Where one looks from, and where to; without a roll.
 *
 * @param yaw   radians from +z, the south, over -x, the west
 * @param pitch radians up */
final case class CityEye(place: Pga3dPoint, yaw: Double, pitch: Double) derives CanEqual {
  def pose: Pga3dMotor = Placement.at(place.x, place.y, place.z, yaw, pitch = pitch).pose

  def forward: Pga3dVector = Placement.turn(yaw, pitch).axisZ

  /** level */
  def right: Pga3dVector = -Placement.turn(yaw).axisX

  /** on a smooth way to another one, turning the short way round */
  def mixed(other: CityEye, share: Double): CityEye = CityEye(
    place + (other.place - place) * share,
    yaw + Math.IEEEremainder(other.yaw - yaw, 2 * Math.PI) * share,
    MathUtil.interpolate(pitch, other.pitch, share))
}


object CityEye {
  def looking(from: Pga3dPoint, to: Pga3dPoint): CityEye = {
    val angles = Placement.anglesOf(to - from)
    CityEye(from, angles.yaw, angles.pitch)
  }
}
