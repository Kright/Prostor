package me.kright.prostor.region.traffic

import me.kright.prostor.region.ListedCells.line
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** Junctions drawn by numbers around 0, 0, for suites; one drives on the right. */
object DrawnJunctions {
  private def oneWay(kind: StreetKind, lanes: Int)(points: (Double, Double)*): Street = Street.of(line(points*), kind, width = 3.1 * lanes + 0.4, isOneWay = true).copy(lanes = lanes)

  /** A ring of 4 lanes, 60 m wide, with five streets of two lanes in and two out, all without a light. */
  def ring: TrafficNet = {
    def at(degrees: Double, far: Double): (Double, Double) = (far * Math.cos(Math.toRadians(degrees)), -far * Math.sin(Math.toRadians(degrees)))
    val arms = Array(0, 72, 144, 216, 288)
    val nodes = (arms.flatMap(arm => Array(arm - 11, arm + 11)) ++ arms.map(_ + 36) ++ arms.flatMap(arm => Array(arm + 22, arm + 50))).map(_.toDouble).sorted
    val ring = nodes.map(at(_, 30))
    net(oneWay(StreetKind.Secondary, lanes = 4)(ring :+ ring.head*).copy(isRoundabout = true) +: ArraySeq.from(arms).flatMap { arm =>
      ArraySeq(
        oneWay(StreetKind.Secondary, lanes = 2)(at(arm - 11, 30), at(arm - 5.5, 55), at(arm - 1.5, 230)),
        oneWay(StreetKind.Secondary, lanes = 2)(at(arm + 1.5, 230), at(arm + 5.5, 55), at(arm + 11, 30)))
    })
  }

  /** Four streets of two carriageways, each with three lanes, with lights where they cross. */
  def crossing: TrafficNet = {
    val (aside, far) = (9.0, 240.0)
    def street(points: (Double, Double)*): Street = oneWay(StreetKind.Primary, lanes = 3)(points*)
    net(
      ArraySeq(
        street((-far, aside), (-aside, aside), (aside, aside), (far, aside)),
        street((far, -aside), (aside, -aside), (-aside, -aside), (-far, -aside)),
        street((aside, far), (aside, aside), (aside, -aside), (aside, -far)),
        street((-aside, -far), (-aside, -aside), (-aside, aside), (-aside, far))),
      for (x <- ArraySeq(-aside, aside); z <- ArraySeq(-aside, aside)) yield RegionSpot.of(GroundPoint(x, z), SpotKind.TrafficLight))
  }

  private def net(streets: ArraySeq[Street], lights: ArraySeq[RegionSpot] = ArraySeq.empty): TrafficNet = {
    val region = Region.of("junction", streets, spots = lights)
    val builder = new TrafficNetBuilder(region.cells, region.heights, isLeftHand = false)
    region.cells.cells.foreach(cell => builder.add(region.cell(cell)))
    builder.result()
  }
}
