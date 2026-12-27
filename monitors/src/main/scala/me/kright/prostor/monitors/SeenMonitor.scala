package me.kright.prostor.monitors

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.prostor.view.Displays

/** How the eyes are before a monitor, for a player who checks it by a tape measure.
 *
 * @param toMiddle of its picture
 * @param toPlane  of its picture, along the normal
 * @param right    how far the eyes are to the right of the middle of this picture, along it, and `up` above it
 * @param angle    from its left edge to its right one */
final case class SeenMonitor(toMiddle: Double, toPlane: Double, right: Double, up: Double, angle: Double) derives CanEqual


object SeenMonitor {
  def of(screen: Pga3dRectangle, eyes: Pga3dPoint = Pga3dPoint(0, 0, 0)): SeenMonitor = {
    val fromMiddle = eyes - screen.center
    SeenMonitor(
      toMiddle = fromMiddle.norm,
      toPlane = fromMiddle antiDotI screen.normalizedNormal,
      right = fromMiddle antiDotI screen.halfRight.normalizedByNorm,
      up = fromMiddle antiDotI screen.halfUp.normalizedByNorm,
      angle = angleBetween(screen.pointAt(-1, 0), screen.pointAt(1, 0), eyes))
  }

  /** from the left edge of the first to the right edge of the last, all the way round: more than half a turn if they reach behind the eyes */
  def angleOfAll(displays: Displays): Double = angleBetween(displays.screens.head.pointAt(-1, 0), displays.screens.last.pointAt(1, 0), displays.head)

  /** as from the ceiling */
  private def angleBetween(left: Pga3dPoint, right: Pga3dPoint, eyes: Pga3dPoint): Double =
    Math.atan2(left.x - eyes.x, left.z - eyes.z) - Math.atan2(right.x - eyes.x, right.z - eyes.z)
}
