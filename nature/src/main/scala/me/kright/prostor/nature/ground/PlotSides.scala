package me.kright.prostor.nature.ground

import me.kright.gametools.pga3d.Pga3dPoint

import scala.collection.immutable.ArraySeq

/** The sides of closed rings as a tree of boxes, each with a piece of one ring or with some whole rings. A place is inside if a line from it towards greater x crosses the sides an odd number of times;
 * of a box that lies whole on that way the two ends of its piece tell it, so only boxes near the place or around it are looked into. */
private[nature] final class PlotSides(rings: ArraySeq[Array[Pga3dPoint]]) {
  import PlotSides.*

  /** x and z of the two ends of each */
  private val sides: Array[Double] = rings.toArray.flatMap(ring => ring.indices.toArray.flatMap { i =>
    val next = ring((i + 1) % ring.length)
    Array(ring(i).x, ring(i).z, next.x, next.z)
  })
  /** of the boxes, each before those in it */
  private val pieces: Array[Piece] = {
    val ofRings = rings.scanLeft(0)(_ + _.length)

    def tree(first: Int, until: Int): Array[Piece] = {
      val within = ofRings.filter(i => i > first && i < until)
      val middle = (first + until) / 2
      val split = if (within.isEmpty) middle else within.minBy(i => Math.abs(i - middle))
      val parts = if (until - first <= ofLeaf) Array.empty[Piece] else tree(first, split) ++ tree(split, until)
      (first, until, parts.length + 1, within.isEmpty) +: parts
    }

    tree(0, ofRings.last)
  }
  /** of each box the first of its numbers in [[sides]] and the one after its last, both 0 for a box with others in it, and the next box that is not in it */
  private val links: Array[Int] = pieces.zipWithIndex.flatMap { (piece, n) =>
    if (piece.count == 1) Array(4 * piece.first, 4 * piece.until, n + 1) else Array(0, 0, n + piece.count)
  }
  /** least and greatest x, then z, and z of the two ends of its piece, for whole rings one z twice */
  private val boxes: Array[Double] = pieces.flatMap { (first, until, _, isOfOne) =>
    val corners = (2 * first until 2 * until).toArray
    val (xs, zs) = (corners.map(i => sides(2 * i)), corners.map(i => sides(2 * i + 1)))
    Array(xs.min - room, xs.max + room, zs.min - room, zs.max + room, zs.head, if (isOfOne) zs.last else zs.head)
  }

  private val count = pieces.length

  /** as [[me.kright.prostor.nature.Plot.fromBorder]] */
  def metresTo(x: Double, z: Double, within: Double): Double = {
    var least = within * within
    var isInside = false
    var n = 0
    while (n < count) {
      val box = ofBox * n
      val toLeast = boxes(box) - x
      val byX = Math.max(0, Math.max(toLeast, x - boxes(box + 1)))
      val byZ = Math.max(0, Math.max(boxes(box + 2) - z, z - boxes(box + 3)))
      val squared = byX * byX + byZ * byZ
      if (squared < least || squared == 0) {
        var i = links(3 * n)
        val end = links(3 * n + 1)
        while (i < end) {
          val dx = sides(i + 2) - sides(i)
          val dz = sides(i + 3) - sides(i + 1)
          val toX = x - sides(i)
          val toZ = z - sides(i + 1)
          val share = Math.clamp((toX * dx + toZ * dz) / (dx * dx + dz * dz), 0.0, 1.0)
          val asideX = toX - share * dx
          val asideZ = toZ - share * dz
          least = Math.min(least, asideX * asideX + asideZ * asideZ)
          if ((toZ < 0) != (z < sides(i + 3)) && toX < dx * toZ / dz) isInside = !isInside
          i += 4
        }
        n += 1
      } else {
        if (toLeast > 0 && (z < boxes(box + 4)) != (z < boxes(box + 5))) isInside = !isInside
        n = links(3 * n + 2)
      }
    }
    val far = if (least < within * within) Math.sqrt(least) else Double.PositiveInfinity
    if (isInside) -far else far
  }
}


private[nature] object PlotSides {
  /** numbers of its sides, how many boxes there are with this one, and whether it is not of several rings */
  private type Piece = (first: Int, until: Int, count: Int, isOfOne: Boolean)
  /** sides at most in a box without others in it */
  private inline val ofLeaf = 16
  /** metres that a box is wider: a corner of it may come out nearer by the side that ends there, by the last bits */
  private inline val room = 1e-9
  /** numbers of a box */
  private inline val ofBox = 6
}
