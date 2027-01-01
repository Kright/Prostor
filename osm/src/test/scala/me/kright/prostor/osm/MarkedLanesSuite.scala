package me.kright.prostor.osm

import me.kright.prostor.region.*
import me.kright.prostor.region.traffic.StreetLanes
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class MarkedLanesSuite extends AnyFunSuite {
  test("each line lies between two lanes that cars keep to, whatever the map tells, and there is none where they share the street") {
    val told = for (kind <- ArraySeq("primary", "tertiary", "residential", "living_street"); lanes <- ArraySeq("", "1", "2", "3", "4"); width <- ArraySeq("", "5", "7", "14"); marks <- ArraySeq("", "yes", "no"); oneway <- ArraySeq("no", "yes"))
      yield ArraySeq("highway" -> kind, "lanes" -> lanes, "width" -> width, "lane_markings" -> marks, "oneway" -> oneway).filter(_(1).nonEmpty)
    val stands = ArraySeq(ArraySeq.empty[(String, String)], ArraySeq("parking:right" -> "lane"), ArraySeq("parking:left" -> "diagonal", "parking:right" -> "no"))
    for (known <- told; parking <- stands; tags = known ++ parking; isLeftHand <- ArraySeq(false, true)) {
      val map = new MapSketch
      map.line(tags*)((50, 250), (450, 250))
      val street = map.plan.streets.head
      val lanes = StreetLanes.of(street, isLeftHand)
      val lines = RoadMarks.of(map.plan, ArraySeq(street), PaintCustom(isLeftHand, hasYellow = false)).map(mark => (mark.a.z + mark.b.z + mark.c.z + mark.d.z) / 4 - 250)
      val between = (lanes.forward ++ lanes.backward).sorted.sliding(2).collect { case Array(a, b) => (a + b) / 2 }.to(ArraySeq)
      def isAmong(line: Double, others: ArraySeq[Double]): Boolean = others.exists(other => Math.abs(other - line) < 0.01)
      assert(if (street.hasMarkedLanes) lines.forall(isAmong(_, between)) && between.forall(isAmong(_, lines)) else lines.isEmpty, s"$tags, on the left: $isLeftHand")
      // who stands where the map tells it is not in a lane
      val edges = ArraySeq(-street.width / 2 + lanes.standingLeft, street.width / 2 - lanes.standingRight)
      if (street.hasMarkedLanes) assert((lanes.forward ++ lanes.backward).forall(lane => lane - street.laneWidth / 2 > edges(0) - 0.25 && lane + street.laneWidth / 2 < edges(1) + 0.25), s"$tags")
    }
  }
}
