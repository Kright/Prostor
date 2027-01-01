package me.kright.prostor.scenery

import me.kright.prostor.osm.MapSketch
import me.kright.prostor.region.{BuildingKind, GeoPoint, RegionCell, RoofShape}
import me.kright.prostor.scenery.houses.HouseLooks
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class HouseLooksSuite extends AnyFunSuite {
  /** a hundred cottages, or an old town of blocks and one flat block in it */
  private def plan(place: GeoPoint, isTown: Boolean, flat: (String, String)*): RegionCell = {
    val map = new MapSketch(place)
    for (row <- 0 until 10; i <- 0 until 10) {
      val (x, z) = (20.0 + 40 * i, 20.0 + 40 * row)
      if (isTown && row == 0 && i == 0) map.box((ArraySeq("building" -> "apartments", "building:levels" -> "5", "roof:shape" -> "flat") ++ flat)*)(x, z, x + 20, z + 20)
      else if (isTown) map.box("building" -> "apartments", "building:levels" -> "5", "roof:shape" -> "gabled", "name" -> "a house")(x, z, x + 20, z + 14)
      else map.box("building" -> "house", "building:levels" -> "2", "roof:shape" -> "gabled")(x, z, x + 10, z + 9)
    }
    map.plan
  }

  private def styles(plan: RegionCell): Map[HouseStyle, Int] = {
    val looks = new HouseLooks(plan)
    plan.buildings.groupMapReduce(looks.of(_).style)(_ => 1)(_ + _).withDefaultValue(0)
  }

  test("cottages are of brick in England, of boards in Sweden, with beams in Germany and never in Bohemia") {
    assert(styles(plan(GeoPoint.ofDegrees(51.5, -0.1), isTown = false))(HouseStyle.BrickCottage) > 60)
    assert(styles(plan(GeoPoint.ofDegrees(60, 15), isTown = false))(HouseStyle.Wooden) > 45)
    assert(styles(plan(GeoPoint.ofDegrees(49.4, 10.2), isTown = false))(HouseStyle.Timbered) > 5)
    assert(styles(plan(GeoPoint.ofDegrees(50.1, 14.4), isTown = false))(HouseStyle.Timbered) == 0)
  }

  test("a flat block in an old town is of today only by a year that the map tells") {
    val venice = GeoPoint.ofDegrees(45.4, 12.3)

    def ofFlat(tags: (String, String)*): HouseStyle = {
      val town = plan(venice, isTown = true, tags*)
      new HouseLooks(town).of(town.buildings.find(_.roof == RoofShape.Flat).get).style
    }
    assert(ofFlat() == HouseStyle.OldPlaster || ofFlat() == HouseStyle.Brick)
    assert(ofFlat("start_date" -> "1972") == HouseStyle.Modern)
  }

  test("tiles are of terracotta in the south and brown in the north, and there a told red is near to them") {
    def reds(place: GeoPoint, colour: (String, String)*): ArraySeq[Double] = {
      val map = new MapSketch(place)
      for (i <- 0 until 20) map.box((ArraySeq("building" -> "house", "roof:shape" -> "gabled", "roof:material" -> "roof_tiles") ++ colour)*)(20 + 20 * i, 20, 32 + 20 * i, 30)
      val plan = map.plan
      plan.buildings.map(new HouseLooks(plan).of(_).roofColor.r)
    }
    def mean(of: ArraySeq[Double]): Double = of.sum / of.length
    val (venice, prague) = (GeoPoint.ofDegrees(45.4, 12.3), GeoPoint.ofDegrees(50.1, 14.4))
    assert(mean(reds(venice)) > 1.6 * mean(reds(prague)))
    assert(Math.abs(mean(reds(venice, "roof:colour" -> "red")) / mean(reds(venice)) - 1) < 0.25)
  }

  test("light falls by night on a large church and a monument, and not on homes") {
    val map = new MapSketch
    map.box("building" -> "church", "height" -> "40")(20, 20, 50, 40)
    map.box("building" -> "apartments", "height" -> "40")(120, 20, 150, 40)
    val plan = map.plan
    val looks = new HouseLooks(plan)
    assert(plan.buildings.map(house => house.kind -> looks.of(house).isSight).toMap == Map(BuildingKind.Church -> true, BuildingKind.Apartments -> false))
  }

  test("a roof is of what the map tells, else of what is the custom of the land") {
    def roofs(plan: RegionCell): Map[RoofStuff, Int] = {
      val looks = new HouseLooks(plan)
      plan.buildings.groupMapReduce(looks.of(_).roof)(_ => 1)(_ + _).withDefaultValue(0)
    }
    assert(roofs(plan(GeoPoint.ofDegrees(55.7, 37.6), isTown = false))(RoofStuff.Metal) == 100)
    assert(roofs(plan(GeoPoint.ofDegrees(50.1, 14.4), isTown = false))(RoofStuff.Tiles) > 80)
    val copper = new MapSketch
    copper.box("building" -> "house", "roof:shape" -> "gabled", "roof:material" -> "copper")(20, 20, 32, 30)
    assert(roofs(copper.plan)(RoofStuff.Copper) == 1)
  }
}
