package me.kright.prostor.engine.camera

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.Placement

/** Where an [[OrbitCamera]] is: `distance` metres before a point, which is in the middle of the picture. Without a roll.
 *
 * @param yaw   of the look, radians to the right of +z, as of a [[FlyingCamera]]
 * @param pitch radians up */
final case class OrbitView(target: Pga3dPoint, distance: Double, yaw: Double = 0, pitch: Double = 0) derives CanEqual {
  require(distance > 0, s"$this: the distance is above 0")

  def forward: Pga3dVector = Placement.turn(yaw, pitch).axisZ

  def eye: Pga3dPoint = target - forward * distance

  /** for `app.look` */
  def pose: Pga3dMotor = Pga3dTranslator.addVector(eye.toVectorUnsafe).geometric(Placement.turn(yaw, pitch))

  /** the same way at the whole of a box
   *
   * @param fovY of the display, radians, which is wider than high */
  def around(box: Pga3dAABB, fovY: Double): OrbitView = {
    val radius = box.halfSize.norm
    copy(target = box.center, distance = if (radius > 0) radius / Math.sin(fovY / 2) else distance)
  }

  /** @param share 0 for this one, 1 for the other; angles go the shorter way */
  def mixed(other: OrbitView, share: Double): OrbitView = OrbitView(
    target = target + (other.target - target) * share,
    distance = distance + (other.distance - distance) * share,
    yaw = yaw + Math.IEEEremainder(other.yaw - yaw, 2 * Math.PI) * share,
    pitch = pitch + (other.pitch - pitch) * share)
}


object OrbitView {
  /** from an eye to a point, which is another */
  def looking(from: Pga3dPoint, to: Pga3dPoint): OrbitView = {
    val way = to - from
    val (yaw, pitch) = Placement.anglesOf(way)
    OrbitView(to, way.norm, yaw, pitch)
  }
}
