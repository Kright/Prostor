package me.kright.prostor.region

import me.kright.gametools.flatarray.{FlatArray, FlatView}
import me.kright.gametools.mathutil.FastRange

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What is done to the outline of a house before it is built. */
object HouseOutline {
  /** Without corners that are less than so far from the line between their neighbours, and holes that vanish by that: a drawn outline has a corner wherever a neighbour begins.
   *
   * @param tolerance metres */
  def simplified(shape: GroundShape, tolerance: Double): GroundShape = {
    val outline = simplified(shape.outline, tolerance)
    if (outline == null) shape else new GroundShape(outline, shape.holes.flatMap(ring => Option(simplified(ring, tolerance))))
  }

  /** null for a ring that has nothing left */
  private def simplified(ring: FlatArray[GroundPoint], tolerance: Double): FlatArray[GroundPoint] | Null = {
    val left = ArrayBuffer.tabulate(ring.size)(ring(_))
    var isDone = false
    while (!isDone && left.length > 3) {
      var (least, which) = (tolerance, -1)
      for (i <- left.indices) {
        val away = distance(left(i), left((i + left.length - 1) % left.length), left((i + 1) % left.length))
        if (away < least) {
          least = away
          which = i
        }
      }
      if (which >= 0) left.remove(which) else isDone = true
    }
    val result = FlatArray.from(left)
    val area = GroundShape.signedArea(result)
    val before = GroundShape.signedArea(ring)
    if (area * before <= 0 || Math.abs(area) < 0.3 * Math.abs(before)) null else result
  }

  /** From a piece of a line. By `nearestOn` it differs in the last bit, and of corners that are as far another one goes. */
  private def distance(point: GroundPoint, from: GroundPoint, to: GroundPoint): Double = (point - from - (to - from) * point.shareOn(from, to)).length

  /** Each edge moved outwards by metres of its own; holes grow smaller by that.
   *
   * @param by of an edge by its number, holes after the outline; less than zero for inwards
   * @return null if an edge is lost by that */
  def moved(shape: GroundShape, by: Int => Double): GroundShape | Null = {
    var first = 0
    val rings = shape.rings.map { ring =>
      val made = moved(ring, i => by(first + i))
      first += ring.size
      made
    }
    if (rings.exists(_ == null)) null else new GroundShape(rings.head.nn, rings.tail.map(_.nn))
  }

  private def moved(ring: FlatArray[GroundPoint], by: Int => Double): FlatArray[GroundPoint] | Null = {
    val n = ring.size
    val result = FlatArray[GroundPoint](n)
    for (i <- FastRange(n)) {
      val before = (i + n - 1) % n
      val (a, b) = (unit(ring(i) - ring(before)), unit(ring((i + 1) % n) - ring(i)))
      val turn = a.right.x * b.x + a.right.z * b.z
      val (ofA, ofB) = (by(before), by(i))
      val step = {
        if (Math.abs(turn) < 0.08) b.right * (if (Math.abs(ofA) > Math.abs(ofB)) ofA else ofB)
        else a * ((ofB - ofA * (a.x * b.x + a.z * b.z)) / -turn) + a.right * ofA
      }
      val most = 3 * Math.max(Math.abs(ofA), Math.abs(ofB))
      result(i) = ring(i) + (if (step.length > most) step * (most / step.length) else step)
    }
    val isKept = (0 until n).forall { i =>
      val (old, made) = (ring((i + 1) % n) - ring(i), result((i + 1) % n) - result(i))
      old.x * made.x + old.z * made.z > 0
    }
    if (isKept) result else null
  }

  private def unit(way: GroundPoint): GroundPoint = way * (1 / Math.max(way.length, 1e-12))
}
