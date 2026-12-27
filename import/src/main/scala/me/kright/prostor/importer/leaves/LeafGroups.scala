package me.kright.prostor.importer.leaves

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.SortKey

import scala.collection.mutable.ArrayBuffer

/**
 * Leaves near to each other and lit alike, in groups that show the same area each. A group at one depth is two at the next, so 2^depth of them,
 * or fewer where one leaf shows more than that.
 *
 * @param weights what is seen of each leaf, above zero
 */
final class LeafGroups(cloud: LeafCloud, weights: Array[Double], val deepest: Int) {
  /** numbers of leaves, group after group at any depth */
  val order: Array[Int] = Array.range(0, cloud.size)

  private val ends = Array.fill(deepest + 1)(ArrayBuffer.empty[Int])
  // a normal turned by a radian is as far as the side of a square of two such leaves
  private val sideOfLeaf = {
    val areas = cloud.areas.sorted
    Math.sqrt(2 * areas(areas.length / 2))
  }

  split(from = 0, until = cloud.size, depth = 0)

  /** where each group ends in `order` */
  def endsAt(depth: Int): Array[Int] = ends(depth).toArray

  private def split(from: Int, until: Int, depth: Int): Unit = {
    ends(depth) += until
    if (depth < deepest) {
      if (until - from == 1) {
        split(from, until, depth + 1)
      } else {
        sort(from, until, widestAxis(from, until))
        val middle = halfOfWeight(from, until)
        split(from, middle, depth + 1)
        split(middle, until, depth + 1)
      }
    }
  }

  private def widestAxis(from: Int, until: Int): Int = {
    var widest = 0
    var largest = -1.0
    for (axis <- FastRange(6)) {
      var low = Double.PositiveInfinity
      var high = Double.NegativeInfinity
      for (i <- FastRange(from, until)) {
        val value = along(axis, order(i))
        low = Math.min(low, value)
        high = Math.max(high, value)
      }
      if (high - low > largest) {
        largest = high - low
        widest = axis
      }
    }
    widest
  }

  private def along(axis: Int, leaf: Int): Double = axis match {
    case 0 => cloud.centers(leaf).x
    case 1 => cloud.centers(leaf).y
    case 2 => cloud.centers(leaf).z
    case 3 => sideOfLeaf * cloud.normals(leaf).x
    case 4 => sideOfLeaf * cloud.normals(leaf).y
    case _ => sideOfLeaf * cloud.normals(leaf).z
  }

  private def sort(from: Int, until: Int, axis: Int): Unit = {
    val keys = new Array[Long](until - from)
    for (i <- FastRange(keys.length)) {
      keys(i) = SortKey.of(along(axis, order(from + i)), order(from + i))
    }
    java.util.Arrays.sort(keys)
    for (i <- FastRange(keys.length)) {
      order(from + i) = SortKey.number(keys(i))
    }
  }

  private def halfOfWeight(from: Int, until: Int): Int = {
    var whole = 0.0
    for (i <- FastRange(from, until)) whole += weights(order(i))
    var middle = from
    var before = 0.0
    while (middle < until - 1 && before + weights(order(middle)) / 2 < whole / 2) {
      before += weights(order(middle))
      middle += 1
    }
    Math.max(middle, from + 1)
  }
}
