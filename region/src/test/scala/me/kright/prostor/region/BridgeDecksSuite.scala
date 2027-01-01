package me.kright.prostor.region

import me.kright.prostor.region.ListedCells.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class BridgeDecksSuite extends AnyFunSuite {
  private def pointsOf(decks: BridgeDecks, street: Street): IndexedSeq[DeckPoint] = {
    val line = decks.line(street.line, street.nodes)
    (0 until line.size).map(line(_))
  }

  /** a bridge of 200 m from the west to the east over a street in its middle, up from the ground by streets */
  private def overStreet: ArraySeq[Street] = ArraySeq(
    Street.of(line((20, 250), (150, 250)), StreetKind.Secondary),
    bridge(StreetKind.Secondary, layer = 1)((150, 250), (350, 250)),
    Street.of(line((350, 250), (480, 250)), StreetKind.Secondary),
    Street.of(line((250, 100), (250, 400))))

  private def bridge(kind: StreetKind, layer: Int)(points: (Double, Double)*): Street = Street.of(line(points*), kind, bridge = BridgeStructure.Beams).copy(layer = layer)

  test("a bridge begins and ends on the ground and leaves 5 m free over a street") {
    val plan = cell(overStreet)
    val decks = plan.decks
    val bridge = plan.streets.find(_.isBridge).get
    val points = pointsOf(decks, bridge)
    assert(decks.carries(bridge) && plan.streets.filterNot(_.isBridge).forall(!decks.carries(_)))
    assert(Math.abs(points.head.y) < 0.05 && Math.abs(points.last.y) < 0.05)
    val deck = BridgeDeck.of(plan).head
    for (z <- ArraySeq(247, 250, 253); x <- 247 to 253) assert(deck.soffit(x, z) > 5, s"at $x, $z")
  }

  test("a deck has no kink: its slope changes little from point to point") {
    val plan = cell(overStreet)
    val points = pointsOf(plan.decks, plan.streets.find(_.isBridge).get)
    val slopes = points.zip(points.tail).map((a, b) => (b.y - a.y) / (b.place - a.place).length)
    assert(slopes.forall(slope => Math.abs(slope) < 0.12))
    assert(slopes.zip(slopes.tail).forall((a, b) => Math.abs(b - a) < 0.045), slopes)
  }

  test("a bridge for feet makes no hump over a street that it cannot clear") {
    val plan = cell(ArraySeq(
      Street.of(line((20, 250), (150, 250)), StreetKind.Pedestrian),
      bridge(StreetKind.Pedestrian, layer = 1)((150, 250), (350, 250)),
      Street.of(line((350, 250), (480, 250)), StreetKind.Pedestrian),
      Street.of(line((180, 100), (180, 400)), StreetKind.Service)))
    assert(pointsOf(plan.decks, plan.streets.find(_.isBridge).get).forall(point => Math.abs(point.y) < 0.1))
  }

  test("streets side by side on one bridge are as high as each other") {
    val plan = cell(overStreet :+ bridge(StreetKind.Sidewalk, layer = 1)((150, 259), (350, 259)))
    val decks = plan.decks
    val (cars, feet) = (pointsOf(decks, plan.streets.find(street => street.isBridge && street.kind.isForCars).get), pointsOf(decks, plan.streets.find(street => street.isBridge && !street.kind.isForCars).get))
    for (at <- cars if at.x > 180 && at.x < 320) assert(Math.abs(at.y - feet.minBy(other => Math.abs(other.x - at.x)).y) < 0.6, at)
  }

  test("of two bridges that a ramp joins, one over the other, each is as high at their crossing as its own middle") {
    val upper = bridge(StreetKind.Primary, layer = 2)((10, 250), (400, 250), (490, 250))
    val lower = bridge(StreetKind.Primary, layer = 1)((250, 10), (250, 400), (250, 490))
    val plan = cell(ArraySeq(upper, lower, bridge(StreetKind.Primary, layer = 1)((400, 250), (390, 330), (330, 390), (250, 400))))
    val decks = BridgeDeck.of(plan)
    def middleOf(way: Street): Double = pointsOf(plan.decks, plan.streets.find(street => street.id == way.id).get).minBy(point => (point.place - GroundPoint(250, 250)).length).y
    assert(middleOf(upper) - middleOf(lower) > 5)
    for (way <- ArraySeq(upper, lower); own = decks.filter(_.streets.exists(street => street.id == way.id))) {
      assert(own.length == 1)
      for (x <- 245 to 255; z <- 245 to 255 if own.head.contains(x, z)) assert(Math.abs(own.head.height(x, z) - middleOf(way)) < 0.6, s"layer ${way.layer} at $x, $z")
    }
    assert(decks.length == 2, "the ramp lies on the deck of one of them")
  }

  test("a ramp that leaves the ground beside a viaduct climbs by its own slope") {
    val ramp = bridge(StreetKind.Primary, layer = 2)((262, 262), (400, 262)).copy(isOneWay = true)
    val plan = cell(
      streets = ArraySeq(
        bridge(StreetKind.Primary, layer = 2)((10, 250), (490, 250)),
        bridge(StreetKind.Primary, layer = 1)((250, 50), (250, 450)),
        Street.of(line((225, 100), (275, 100))),
        ramp,
        Street.of(line((262, 262), (262, 300)))),
      rails = ArraySeq(200.0, 225.0).map(z => Rail.of(line((100, z), (400, z)), RailKind.Train)))
    val decks = plan.decks
    val points = pointsOf(decks, plan.streets.find(street => street.id == ramp.id).get)
    val viaduct = pointsOf(decks, plan.streets.find(street => street.layer == 2 && street.id != ramp.id).get)
    assert(viaduct.map(_.y).max > 5)
    for ((a, b) <- points.zip(points.tail)) assert(Math.abs(b.y - a.y) <= 0.09 * (b.place - a.place).length, points.map(_.y))
  }
}
