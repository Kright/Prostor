package me.kright.prostor.editor

import scala.collection.immutable.ArraySeq

private object PixelTouch {
  /** Whether the convex hull of some points has a point in common with the rectangle between two corners. */
  def isTouching(points: ArraySeq[(x: Double, y: Double)], x0: Double, y0: Double, x1: Double, y1: Double): Boolean = {
    val rectangle = ArraySeq((x = x0, y = y0), (x = x1, y = y0), (x = x0, y = y1), (x = x1, y = y1))

    def isApartAlong(x: Double, y: Double): Boolean = {
      val (here, there) = (points.map(point => point.x * x + point.y * y), rectangle.map(point => point.x * x + point.y * y))
      here.max < there.min || there.max < here.min
    }

    // two convex figures that are apart are so along the normal of an edge of one of them, and the edges are among the pairs
    points.nonEmpty && !isApartAlong(1, 0) && !isApartAlong(0, 1) &&
      !points.combinations(2).exists(pair => isApartAlong(pair(1).y - pair(0).y, pair(0).x - pair(1).x))
  }
}
