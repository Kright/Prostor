package me.kright.prostor.region.surface

import me.kright.prostor.region.{GroundPartition, GroundPoint}

import scala.collection.immutable.ArraySeq

/** Edges that go around pieces of the ground: a kerb, the border of a bridge.
 *
 * @param corners where they begin, each goes to the next corner of its triangle */
private[surface] final class Rim(pieces: GroundPartition, val corners: ArraySeq[Int]) {
  /** by points: the edge that begins there and the one that ends there, -1 for none */
  private val after, before = Array.fill(pieces.points.size)(-1)
  for (corner <- corners) {
    after(pieces.corners(corner)) = corner
    before(pieces.corners(pieces.next(corner))) = corner
  }

  /** The place beside an end of an edge that is so many metres within the piece; edges that meet at a point have one there. */
  def inner(point: Int, corner: Int, metres: Double): GroundPoint = {
    val (one, two) = (inwards(if (before(point) >= 0) before(point) else corner), inwards(if (after(point) >= 0) after(point) else corner))
    val share = 1 + one.x * two.x + one.z * two.z
    pieces.points(point) + (one + two) * (metres / Math.max(share, 0.6))
  }

  private def inwards(corner: Int): GroundPoint = {
    val way = pieces.points(pieces.corners(pieces.next(corner))) - pieces.points(pieces.corners(corner))
    way.right * (-1 / way.length)
  }
}
