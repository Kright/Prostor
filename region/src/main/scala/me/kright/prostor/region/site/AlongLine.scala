package me.kright.prostor.region.site

import me.kright.prostor.region.{GroundLine, GroundPoint}


/** Walks along a line of the map. */
object AlongLine {
  /** @param from metres from its beginning
   * @param take the metres, the place on the line and the unit way there */
  inline def every(line: GroundLine, from: Double, step: Double)(inline take: (Double, GroundPoint, GroundPoint) => Unit): Unit = {
    var next = from
    var passed = 0.0
    for (i <- 0 until line.points.size - 1) {
      val a = line.points(i)
      val way = line.points(i + 1) - a
      val length = way.length
      while (next < passed + length) {
        take(next, a + way * ((next - passed) / length), way * (1 / length))
        next += step
      }
      passed += length
    }
  }

  /** the nearest place on it, with the unit way there and how far it is */
  def nearest(line: GroundLine, to: GroundPoint): (at: GroundPoint, way: GroundPoint, metres: Double) = {
    var best = (at = line.points(0), way = GroundPoint(1, 0), metres = Double.PositiveInfinity)
    for (i <- 0 until line.points.size - 1) {
      val (a, b) = (line.points(i), line.points(i + 1))
      val at = to.nearestOn(a, b)
      val far = (to - at).length
      if (far < best.metres) best = (at = at, way = (b - a) * (1 / (b - a).length), metres = far)
    }
    best
  }
}
