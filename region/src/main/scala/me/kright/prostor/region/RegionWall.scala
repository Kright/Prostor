package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** An upright face that lets nobody through: of a house, a rail or a pier of a bridge, a fence.
 *
 * @param from   its foot, as `to`: who goes from the one to the other has what is free on the right
 * @param height metres over the foot, at both ends */
final case class RegionWall(from: Pga3dPoint, to: Pga3dPoint, height: Double) derives CanEqual, FlatDoubleSerializer {
  /** level, of the length 1, to the free side */
  def outwards: Pga3dVector = {
    val (wayX, wayZ) = (to.x - from.x, to.z - from.z)
    val length = Math.max(Math.hypot(wayX, wayZ), 1e-9)
    Pga3dVector(-wayZ / length, 0, wayX / length)
  }
}
