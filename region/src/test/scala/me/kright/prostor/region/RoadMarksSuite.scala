package me.kright.prostor.region

import me.kright.prostor.region.ListedCells.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class RoadMarksSuite extends AnyFunSuite {
  private val european = PaintCustom(isLeftHand = false, hasYellow = false)

  private def middle(mark: RoadMark): GroundPoint = (mark.a + mark.b + mark.c + mark.d) * 0.25

  private def marksOf(streets: ArraySeq[Street], custom: PaintCustom = european, spots: ArraySeq[RegionSpot] = ArraySeq.empty): ArraySeq[RoadMark] = {
    val plan = cell(streets, spots = spots)
    RoadMarks.of(plan, plan.streets, custom)
  }

  /** of two lanes */
  private def street(kind: StreetKind)(points: (Double, Double)*): Street = Street.of(line(points*), kind, width = 7)

  private val crossroads = ArraySeq(street(StreetKind.Secondary)((50, 250), (450, 250)), street(StreetKind.Residential)((250, 50), (250, 450)))

  private def lengthAlongX(mark: RoadMark): Double = ArraySeq(mark.a, mark.b, mark.c, mark.d).map(_.x).max - ArraySeq(mark.a, mark.b, mark.c, mark.d).map(_.x).min

  test("lines of the middle end before a junction") {
    val marks = marksOf(crossroads)
    assert(marks.exists(mark => Math.abs(middle(mark).z - 250) < 0.1 && middle(mark).x < 230))
    assert(!marks.exists(mark => (middle(mark) - GroundPoint(250, 250)).length < 4))
  }

  test("the lesser street has a line on the half that comes, on the other side where they drive on the left") {
    def isBeforeJunction(mark: RoadMark): Boolean = middle(mark).z > 253 && middle(mark).z < 262 && lengthAlongX(mark) > 0.3 && Math.abs(middle(mark).x - 250) > 0.5
    val (right, left) = (marksOf(crossroads).filter(isBeforeJunction), marksOf(crossroads, european.copy(isLeftHand = true)).filter(isBeforeJunction))
    assert(right.nonEmpty && right.forall(middle(_).x > 250))
    assert(left.nonEmpty && left.forall(middle(_).x < 250))
  }

  test("a zebra lies where a crossing is told, and none where it is not marked") {
    def withCrossing(paint: CrossingPaint): ArraySeq[RoadMark] =
      marksOf(ArraySeq(street(StreetKind.Secondary)((50, 250), (450, 250))), spots = ArraySeq(RegionSpot.of(GroundPoint(150, 250), SpotKind.Crossing).copy(crossing = paint)))
    def bars(marks: ArraySeq[RoadMark]): Int = marks.count(mark => Math.abs(middle(mark).x - 150) < 0.1)
    assert(bars(withCrossing(CrossingPaint.Zebra)) >= 5 && bars(withCrossing(CrossingPaint.Unmarked)) <= 1)
  }

  test("a road that is cut into short streets is painted as one") {
    def road(xs: Double*): ArraySeq[Street] = ArraySeq.from(xs.zip(xs.tail)).map((from, to) => street(StreetKind.Tertiary)((from, 250), (to, 250)))
    def painted(marks: ArraySeq[RoadMark]): Set[Int] =
      (600 until 4400).filter(i => marks.exists(mark => { val at = middle(mark).x; Math.abs(i * 0.1 - at) < lengthAlongX(mark) / 2 })).toSet
    val (whole, cut) = (painted(marksOf(road(50, 450))), painted(marksOf(road(50, 61, 83, 120, 131, 290, 302, 450))))
    assert(whole.size > 500 && whole.size < 3000)
    assert((whole diff cut).size + (cut diff whole).size < 20)
  }

  test("two carriageways drawn over each other have no line of one among the lanes of the other") {
    val carriageways = ArraySeq(250.0, 255.0).map(z => Street.of(line((50, z), (450, z)), StreetKind.Primary, width = 14, isOneWay = true).copy(lanes = 4))
    val lines = marksOf(carriageways).map(mark => middle(mark).z)
    assert(ArraySeq(246.6, 250.0, 255.0, 258.4).forall(own => lines.exists(z => Math.abs(z - own) < 0.3)), lines.distinct)
    assert(!lines.exists(z => z > 250.5 && z < 254.5), lines.distinct)
  }

  test("the lanes of a ring are painted past the streets that come to it, and these have a broken line before it") {
    val ring = for (i <- 0 until 12) yield (250 + 30 * Math.cos(i * Math.PI / 6), 250 + 30 * Math.sin(i * Math.PI / 6))
    val marks = marksOf(ArraySeq(
      Street.of(line(ring :+ ring.head*), StreetKind.Secondary, width = 8, isOneWay = true).copy(lanes = 2, isRoundabout = true),
      street(StreetKind.Secondary)((450, 250), (280, 250))))
    def isOfRing(mark: RoadMark): Boolean = Math.abs((middle(mark) - GroundPoint(250, 250)).length - 29.5) < 1.2
    val around = marks.filter(isOfRing).map(mark => Math.atan2(middle(mark).z - 250, middle(mark).x - 250) * 30).sorted
    val gaps = around.zip(around.tail).map((from, to) => to - from)
    assert(around.length > 10 && gaps.max < 14, "metres between the dashes")
    // on the half of who comes, broken
    assert(marks.count(mark => middle(mark).x > 283 && middle(mark).x < 290 && middle(mark).z < 249.9 && lengthAlongX(mark) < 0.5) >= 3)
  }

  test("the middle is a pair of yellow lines where that is the custom") {
    val marks = marksOf(crossroads, european.copy(hasYellow = true)).filter(_.isYellow)
    assert(marks.map(mark => Math.round((middle(mark).z - 250) * 100)).filter(_.abs < 50).toSet == Set(-13L, 13L))
  }

  test("a tunnel among the streets has no paint, and the street that comes out of it has its own") {
    val tunnel = street(StreetKind.Secondary)((50, 250), (250, 250)).copy(isTunnel = true, layer = -1)
    val xs = marksOf(ArraySeq(tunnel, street(StreetKind.Secondary)((250, 250), (450, 250)))).map(middle(_).x)
    assert(xs.nonEmpty && xs.forall(_ > 250))
  }
}
