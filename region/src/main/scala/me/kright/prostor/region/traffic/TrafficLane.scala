package me.kright.prostor.region.traffic

import me.kright.prostor.region.{GroundPoint, StreetKind}


/** A way that is being made.
 *
 * @param points of the axle in front
 * @param speed  m/s on a straight
 * @param stop   metres before its end where one waits: before a zebra, or a line
 * @param of     the road that it is a lane of, -1 for a turn
 * @param isOfRing round a ring, where one goes before who comes to it
 * @param rank   and `green` of a turn: as in a [[TrafficNet]]
 * @param number of the lane from the middle of the road, and of how many */
private final class TrafficLane(val points: Array[GroundPoint], val heights: Array[Double], val speed: Double, val stop: Double, val of: Int, val number: Int, val count: Int, val kind: StreetKind, val nodeFrom: Long, val nodeTo: Long,
                                val isOfRing: Boolean = false, val rank: Int = 0, val green: Double = Double.NaN) {
  var next: List[Int] = Nil

  def begin: GroundPoint = points(0)

  def end: GroundPoint = points(points.length - 1)

  def wayIn: GroundPoint = TrafficLane.unit(points(1) - points(0))

  def wayOut: GroundPoint = TrafficLane.unit(points(points.length - 1) - points(points.length - 2))

  def length: Double = (0 until points.length - 1).iterator.map(i => (points(i + 1) - points(i)).length).sum
}


private object TrafficLane {
  def unit(way: GroundPoint): GroundPoint = way * (1 / Math.max(way.length, 1e-9))
}
