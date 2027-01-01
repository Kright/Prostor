package me.kright.prostor.region.traffic

import scala.collection.mutable
import scala.util.hashing.byteswap64

/** Where cars drive: ways, each a line of points for the axle in front. A way is a lane between two crossings or a turn over one: after a lane come turns, after a turn one lane.
 * Never changes; all of it in flat arrays, for thousands of cars ask in each frame.
 *
 * @param first     point of a way in the arrays of points, and of the one after the last
 * @param x         and `y`, `z` of points; `y` is of the carriageway
 * @param along     metres from the beginning of the way
 * @param most      m/s at a point: by the street, by bends, and by what comes behind it, for one brakes before
 * @param nextFirst where the ways after a way begin in `next`
 * @param isTurn    of ways
 * @param stop      of a lane: metres before its end where one waits for the turn
 * @param foeFirst  where the turns that a turn crosses begin in `foes`
 * @param rank      of a turn: at a crossing who has a higher one waits for who comes along a lower one
 * @param green     of a turn: the second of a [[Crossings.cycle]] when its light becomes green, NaN where there is none
 * @param weight    of a way: how likely a car is there, 0 for turns
 * @param choice    of a way: how likely it is chosen among those after a lane */
final class TrafficNet(val first: Array[Int], val x: Array[Double], val y: Array[Double], val z: Array[Double], val along: Array[Double], val most: Array[Double],
                       val nextFirst: Array[Int], val next: Array[Int], val isTurn: Array[Boolean], val stop: Array[Double], val foeFirst: Array[Int], val foes: Array[Int], val rank: Array[Int], val green: Array[Double], val weight: Array[Double], val choice: Array[Double]) {
  def ways: Int = first.length - 1

  def length(way: Int): Double = along(first(way + 1) - 1)

  /** by its ends and its length: the same for the same lane of the same streets, whatever else is in a net */
  val keys: Array[Long] = Array.tabulate(ways) { way =>
    val (from, to) = (first(way), first(way + 1) - 1)
    Array(x(from), z(from), x(to), z(to), length(way)).foldLeft(0L)((hash, value) => byteswap64(hash * 31 + Math.round(value * 16)))
  }
  private val numbers: mutable.LongMap[Int] = {
    val made = new mutable.LongMap[Int](2 * ways)
    for (way <- 0 until ways) made(keys(way)) = way
    made
  }

  /** the way with such a key, -1 if there is none */
  def numberOf(key: Long): Int = numbers.getOrElse(key, -1)

  /** the last point of a way that is not farther than that */
  def pointAt(way: Int, metres: Double): Int = {
    var i = first(way)
    while (i + 2 < first(way + 1) && along(i + 1) < metres) i += 1
    i
  }

  val totalWeight: Double = weight.sum

  def isEmpty: Boolean = totalWeight == 0

  /** km of lanes */
  def kilometres: Double = (0 until ways).iterator.filter(!isTurn(_)).map(length).sum / 1000
}


object TrafficNet {
  val empty: TrafficNet = new TrafficNet(Array(0), Array.empty, Array.empty, Array.empty, Array.empty, Array.empty, Array(0), Array.empty, Array.empty, Array.empty, Array(0), Array.empty, Array.empty, Array.empty, Array.empty, Array.empty)

  /** m/s², of a driver who sees what comes */
  val braking: Double = 1.7
}
