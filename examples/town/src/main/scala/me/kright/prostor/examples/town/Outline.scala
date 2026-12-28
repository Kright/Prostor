package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** A convex shape on the ground. Who stands outside and looks at a side has its first corner on the left. */
final class Outline private(val corners: ArraySeq[Pga3dPoint]) {
  def size: Int = corners.size

  def corner(i: Int): Pga3dPoint = corners(Math.floorMod(i, size))

  /** of the side from corner `i` to the next one, unit */
  def along(i: Int): Pga3dVector = (corner(i + 1) - corner(i)).normalizedByNorm

  def outwards(i: Int): Pga3dVector = Outline.outwards(along(i))

  /** radians between the side before a corner and the one after it */
  def turn(i: Int): Double = Math.acos(Math.clamp(along(i - 1).antiDotI(along(i)), -1.0, 1.0))

  /** @param by metres that a side moves inwards */
  def inset(by: Int => Double): Outline = {
    val moved = ArraySeq.tabulate(size)(i => corner(i) - outwards(i) * by(i))
    new Outline(ArraySeq.tabulate(size) { i =>
      val (before, after) = (along(i - 1), along(i))
      val across = before.antiDotI(outwards(i))
      // two sides of one line meet anywhere on it
      if (Math.abs(across) < 1e-3) moved(i)
      else {
        val from = moved(Math.floorMod(i - 1, size))
        from + before * ((moved(i) - from).antiDotI(outwards(i)) / across)
      }
    })
  }

  /** metres to the farthest of the lines of its sides that a place is outside of; negative within */
  def distance(x: Double, z: Double): Double = {
    var most = Double.NegativeInfinity
    var i = 0
    while (i < size) {
      val (from, to) = (corners(i), corners(if (i + 1 == size) 0 else i + 1))
      val (alongX, alongZ) = (to.x - from.x, to.z - from.z)
      most = Math.max(most, ((z - from.z) * alongX - (x - from.x) * alongZ) / Math.hypot(alongX, alongZ))
      i += 1
    }
    most
  }
}


object Outline {
  /** in either order */
  def of(corners: ArraySeq[Pga3dPoint]): Outline = {
    val twiceArea = corners.indices.map { i =>
      val (a, b) = (corners(i), corners((i + 1) % corners.size))
      a.x * b.z - b.x * a.z
    }.sum
    val made = new Outline(if (twiceArea < 0) corners else corners.reverse)
    for (i <- made.corners.indices; corner = made.corner(i)) {
      require(made.along(i - 1).antiDotI(made.outwards(i)) > -1e-3, s"an outline is convex, and the corner at x ${corner.x}, z ${corner.z} goes inwards")
    }
    made
  }

  def outwards(along: Pga3dVector): Pga3dVector = Pga3dVector(-along.z, 0, along.x)
}
