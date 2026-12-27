package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.Placement

/** a line that a part turns about */
final case class Hinge(from: Pga3dPoint, to: Pga3dPoint) {
  /** @param angle radians, clockwise to who looks along the line */
  def turned(angle: Double): Placement = Placement((to v from).normalizedByBulk.exp(angle / 2))
}
