package me.kright.prostor.scenery.green

import me.kright.prostor.region.{GroundPoint, GroundShape}
import org.locationtech.jts.algorithm.MinimumAreaRectangle

/** The rectangle around a shape. */
object ShapeAxes {
  /** the unit way along its longer side, and both its sides, metres */
  def of(shape: GroundShape): (along: GroundPoint, sides: GroundPoint) = {
    val corners = MinimumAreaRectangle.getMinimumRectangle(shape.toJts).nn.getCoordinates.nn
    if (corners.length < 4) (along = GroundPoint(1, 0), sides = GroundPoint(0, 0)) else {
      val first = GroundPoint(corners(1).x - corners(0).x, corners(1).y - corners(0).y)
      val second = GroundPoint(corners(2).x - corners(1).x, corners(2).y - corners(1).y)
      val (long, short) = if (first.length >= second.length) (first, second) else (second, first)
      (along = long * (1 / Math.max(long.length, 1e-6)), sides = GroundPoint(long.length, short.length))
    }
  }
}
