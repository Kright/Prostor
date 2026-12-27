package me.kright.prostor.loading

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB

/** From where a viewer is to where they will be. */
private[loading] final class WayAhead(from: Pga3dPoint, to: Pga3dPoint) {
  private val isStill = from == to

  /** metres, from the nearest point of the way to the nearest of the box; to a centimetre or a millionth of the way */
  def distanceTo(box: Pga3dAABB): Double = if (isStill) at(box, 0) else {
    // it falls, then rises
    var (low, high) = (0.0, 1.0)
    for (_ <- 0 until 34) {
      val third = (high - low) / 3
      if (at(box, low + third) <= at(box, high - third)) high -= third else low += third
    }
    Math.min(at(box, low), Math.min(at(box, 0), at(box, 1)))
  }

  private def at(box: Pga3dAABB, share: Double): Double = box.distanceTo(from + (to - from) * share)
}
