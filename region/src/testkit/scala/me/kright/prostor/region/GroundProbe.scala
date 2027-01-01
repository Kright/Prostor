package me.kright.prostor.region

import scala.collection.immutable.ArraySeq

/** Asks a partition of the ground what lies where, by going over all of its triangles. */
final class GroundProbe(pieces: GroundPartition) {
  def triangle(t: Int): (GroundPoint, GroundPoint, GroundPoint) =
    (pieces.points(pieces.corners(3 * t)), pieces.points(pieces.corners(3 * t + 1)), pieces.points(pieces.corners(3 * t + 2)))

  /** half of the cross product, more than 0 for a triangle that is seen from above */
  def area(t: Int): Double = {
    val (a, b, c) = triangle(t)
    ((b.z - a.z) * (c.x - a.x) - (b.x - a.x) * (c.z - a.z)) / 2
  }

  def areas: IndexedSeq[Double] = (0 until pieces.triangles).map(area)

  def regionAt(x: Double, z: Double): Int = {
    def side(a: GroundPoint, b: GroundPoint): Double = (b.x - a.x) * (z - a.z) - (b.z - a.z) * (x - a.x)
    val found = (0 until pieces.triangles).find { t =>
      val (a, b, c) = triangle(t)
      val sides = ArraySeq(side(a, b), side(b, c), side(c, a))
      sides.forall(_ >= 0) || sides.forall(_ <= 0)
    }
    pieces.regions(found.get)
  }

  def borderPoints(isOnBorder: GroundPoint => Boolean): Set[GroundPoint] = pieces.corners.iterator.map(pieces.points(_)).filter(isOnBorder).toSet
}
