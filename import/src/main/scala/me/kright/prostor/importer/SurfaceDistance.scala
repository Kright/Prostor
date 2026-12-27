package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dTriangle}
import me.kright.prostor.importer.leaves.{ShownPoint, ShownTriangles}

import scala.collection.immutable.ArraySeq

/**
 * How far points are from being shown by a version of a mesh, by a tree of boxes over its triangles: the least difference of
 * [[ShownTriangles]]. Node `i` has the children `2i + 1` and `2i + 2`, each with half of its triangles; which ones follows from the way down, so a
 * node is its box and nothing else. It counts what it does, so it is for one thread.
 */
final class SurfaceDistance(val version: ShownTriangles, val metresPerUv: Double) {
  private val triangles: FlatArray[Pga3dTriangle] = version.triangles
  require(triangles.size > 0, "there is no surface to measure the distance to")

  private val centers: FlatArray[Pga3dPoint] = FlatArray[Pga3dPoint](triangles.size)
  triangles.foreachWithIndex((triangle, i) => centers(i) = triangle.center)

  private val order: Array[Int] = Array.range(0, triangles.size)
  private val boxes: FlatArray[Pga3dAABB] = FlatArray[Pga3dAABB](nodeCount(triangles.size))
  build(node = 0, from = 0, until = triangles.size)

  private[importer] var visitedNodes = 0L

  def to(point: ShownPoint): Double =
    Math.sqrt(nearestSquare(0, 0, triangles.size, point.place, Double.PositiveInfinity, enough = 0)(version.differenceSquare(_, point, metresPerUv)))

  /** Metres from a place to the nearest of the triangles that are counted, whatever they show; `farthest` if there is none so near.
   *
   * @param enough where one is no farther than this, it does for the nearest */
  def within(farthest: Double, place: Pga3dPoint, enough: Double)(isCounted: Int => Boolean): Double =
    Math.sqrt(nearestSquare(0, 0, triangles.size, place, farthest * farthest, enough * enough) { triangle =>
      if (isCounted(triangle)) triangles(triangle).distanceSquareTo(place) else Double.PositiveInfinity
    })

  /**
   * `share` of the points, from 0 to 1, are no farther than this, by their number and by the area of their triangles. Where triangles cross each
   * other everywhere the boxes help little, and it is found by fewer of the points, evenly chosen.
   */
  def percentile(points: ArraySeq[ShownPoint], share: Double): Double = {
    val distances = Array.newBuilder[(distance: Double, area: Double)]
    val enough = visitedNodes + SurfaceDistance.enoughNodes
    var turn = 0
    while (turn < SurfaceDistance.turns && visitedNodes < enough) {
      for (i <- turn until points.size by SurfaceDistance.turns) {
        distances += ((to(points(i)), points(i).area))
      }
      turn += 1
    }
    val sorted = distances.result().sortBy(_.distance)
    val byNumber = Math.max(0, Math.ceil(share * sorted.length).toInt - 1)
    val areas = sorted.map(_.area).scanLeft(0.0)(_ + _).tail
    val byArea = areas.indexWhere(_ >= share * areas.last)
    sorted(Math.max(byNumber, byArea)).distance
  }

  private def nodeCount(triangleCount: Int): Int =
    if (triangleCount <= SurfaceDistance.leafSize) 1 else 2 * nodeCount(triangleCount - triangleCount / 2) + 1

  private def build(node: Int, from: Int, until: Int): Unit = {
    var box = triangles(order(from)).toAABB
    for (i <- FastRange(from + 1, until)) {
      box = box.union(triangles(order(i)))
    }
    boxes(node) = box

    if (until - from > SurfaceDistance.leafSize) {
      val size = box.size
      val axis = if (size.x >= size.y && size.x >= size.z) 0 else if (size.y >= size.z) 1 else 2
      val middle = from + (until - from) / 2
      splitAt(middle, from, until, axis)
      build(2 * node + 1, from, middle)
      build(2 * node + 2, middle, until)
    }
  }

  /** Quickselect: the centres before `middle` are no farther along the axis than those after. */
  private def splitAt(middle: Int, from: Int, until: Int, axis: Int): Unit = {
    var low = from
    var high = until - 1
    while (low < high) {
      val pivot = center(order((low + high) >>> 1), axis)
      var i = low
      var j = high
      while (i <= j) {
        while (center(order(i), axis) < pivot) i += 1
        while (center(order(j), axis) > pivot) j -= 1
        if (i <= j) {
          val moved = order(i)
          order(i) = order(j)
          order(j) = moved
          i += 1
          j -= 1
        }
      }
      if (middle <= j) high = j
      else if (middle >= i) low = i
      else return
    }
  }

  private def center(triangle: Int, axis: Int): Double = {
    val point = centers(triangle)
    if (axis == 0) point.x else if (axis == 1) point.y else point.z
  }

  private def nearestSquare(node: Int, from: Int, until: Int, place: Pga3dPoint, known: Double, enough: Double)(differenceSquare: Int => Double): Double = {
    visitedNodes += 1
    var best = known
    if (best <= enough) return best

    if (until - from <= SurfaceDistance.leafSize) {
      for (i <- FastRange(from, until)) {
        if (triangles(order(i)).distanceSquareTo(place) < best) {
          best = Math.min(best, differenceSquare(order(i)))
        }
      }
    } else {
      val middle = from + (until - from) / 2
      val left = boxes(2 * node + 1).distanceSquareTo(place)
      val right = boxes(2 * node + 2).distanceSquareTo(place)
      val leftFirst = left < right
      if (leftFirst && left < best) best = nearestSquare(2 * node + 1, from, middle, place, best, enough)(differenceSquare)
      if (right < best) best = nearestSquare(2 * node + 2, middle, until, place, best, enough)(differenceSquare)
      if (!leftFirst && left < best) best = nearestSquare(2 * node + 1, from, middle, place, best, enough)(differenceSquare)
    }
    best
  }
}

object SurfaceDistance {
  private inline val leafSize = 4

  /** the points are taken in so many turns, each turn over the whole surface */
  private inline val turns = 64

  // about a second; the meshes of `tools/models` take up to 2.4 million for 10 000 points
  private inline val enoughNodes = 20_000_000L
}
