package me.kright.prostor.scenery.houses

import me.kright.prostor.region.{GroundPoint, GroundShape}


/** Where the windows of a house are along its outline: whole bays from corner to corner, and round a corner that hardly turns, so that no window is cut. */
final class WallLayout(shape: GroundShape, usualBay: Double) {
  private val count = shape.outline.size + shape.holes.map(_.size).sum
  /** where an edge begins, in bays */
  val from: Array[Double] = new Array(count)
  val to: Array[Double] = new Array(count)
  /** metres of a bay along each edge */
  val bay: Array[Double] = new Array(count)

  private var first = 0
  for (ring <- shape.rings) {
    val n = ring.size
    def way(i: Int): GroundPoint = ring((i + 1) % n) - ring(i)
    def isCorner(i: Int): Boolean = {
      val (before, after) = (way((i + n - 1) % n), way(i))
      before.x * after.x + before.z * after.z < WallLayout.bend * before.length * after.length
    }

    val start = Math.max((0 until n).indexWhere(isCorner), 0)
    var i = 0
    while (i < n) {
      var last = i
      while (last + 1 < n && !isCorner((start + last + 1) % n)) last += 1
      val length = (i to last).map(k => way((start + k) % n).length).sum
      val bays = Math.max(1, Math.round(length / usualBay))
      var gone = 0.0
      for (k <- i to last) {
        val edge = first + (start + k) % n
        val here = way((start + k) % n).length
        from(edge) = gone / length * bays
        gone += here
        to(edge) = gone / length * bays
        // a wall too narrow for a window has none
        bay(edge) = if (length < 0.55 * usualBay) 0 else length / bays
      }
      i = last + 1
    }
    first += n
  }
}


private object WallLayout {
  /** the cosine of the angle from which on a corner is one */
  val bend: Double = Math.cos(Math.toRadians(28))
}
