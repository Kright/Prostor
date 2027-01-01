package me.kright.prostor.osm

import me.kright.gametools.flatarray.FlatView.*
import me.kright.prostor.model.{CellRange, LinearColor, WorldCell}
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import scala.collection.immutable.ArraySeq

class CellReaderSuite extends AnyFunSuite {
  test("a fountain that is told as water and as a wall is a basin with a low rim, a wall beside it is as high as any") {
    val map = new MapSketch
    map.box("natural" -> "water", "amenity" -> "fountain", "barrier" -> "wall")(100, 100, 120, 120)
    map.line("barrier" -> "wall")((200, 100), (240, 100))
    val plan = map.plan
    assert(plan.waters.map(_.kind) == ArraySeq(WaterKind.Basin) && plan.waters.forall(_.isFountain))
    assert(plan.rows.map(_.height).sorted == ArraySeq(0.5, RowKind.Wall.usualHeight))
  }

  test("broken shapes of a map leave the rest of the ground as it is") {
    val map = new MapSketch
    map.line("highway" -> "residential", "width" -> "6")((50, 250), (450, 250))
    map.ring("leisure" -> "park")((100, 100), (200, 200), (200, 100), (100, 200))
    map.line("highway" -> "footway")((300, 300), (300, 300.001))
    map.ring("landuse" -> "grass")((300, 100), (400, 100), (300, 100.0001))
    val ground = GroundPlan.of(map.plan)
    assert(ground.failed == 0 && ground.uses(new GroundProbe(ground.pieces).regionAt(250, 250)) == RegionGroundKind.Roadway)
  }

  test("a lake of two ways has a hole for its island, and a broken ring is left out and counted") {
    val map = new MapSketch
    val west = map.line()((100, 100), (100, 300), (200, 300))
    val east = map.line()((100, 100), (200, 100), (200, 300))
    val island = map.ring()((140, 180), (160, 180), (160, 220), (140, 220))
    map.multipolygon("natural" -> "water")(west, east)(island)
    map.multipolygon("natural" -> "wood")(map.line()((10, 10), (20, 10), (20, 20)))()
    val features = map.features(CellRange(0, 0, 0, 0, RegionCell.side))
    val lake = map.plan.waters.head

    assert(lake.kind == WaterKind.Lake && lake.shape.holes.length == 1 && Math.abs(lake.shape.area - 19_200) < 1)
    assert(GroundShape.signedArea(lake.shape.outline) > 0 && GroundShape.signedArea(lake.shape.holes(0)) < 0)
    assert(lake.shape.contains(120, 200) && !lake.shape.contains(150, 200))
    assert(features.leftOut == 1 && features.areas.length == 1)
  }

  test("the sea lies to the right of its coast, with an island in it") {
    val sea = InventedTowns.coast.plan.waters.filter(_.kind == WaterKind.Sea)

    assert(sea.exists(_.shape.contains(450, 100)) && sea.exists(_.shape.contains(350, 230)))
    assert(!sea.exists(_.shape.contains(100, 100)) && !sea.exists(_.shape.contains(420, 230)))
  }

  test("parts take the place of a house, all of them with its foot") {
    val town = InventedTowns.town().plans(CellRange(-1, -1, 0, 0, RegionCell.side))
    val church = town(WorldCell(-1, 0, RegionCell.side)).buildings.filter(_.kind == BuildingKind.Church)

    assert(church.length == 2 && church.map(_.whole).distinct.length == 1 && church.map(_.foot).distinct.length == 1)
    assert(church.map(_.height).sorted == Seq(18.0, 45.0) && church.map(_.eaves).sorted == Seq(10.0, 27.0))
    assert(Seq(WorldCell(-1, -1, RegionCell.side), WorldCell(0, 0, RegionCell.side), WorldCell(0, -1, RegionCell.side)).forall(town(_).buildings.forall(_.kind != BuildingKind.Church)))
  }

  test("a tower of which the map has the top alone stands on the ground, and nothing of it is there twice") {
    val map = new MapSketch
    val tower = map.box("building" -> "tower", "height" -> "41")(100, 100, 110, 110)
    map.box("building:part" -> "yes", "min_height" -> "41", "height" -> "65")(100, 100, 110, 110)
    map.box("building:part" -> "yes", "min_height" -> "38", "height" -> "50")(98, 98, 102, 102)
    val all = map.plan.buildings.sortBy(_.minHeight)

    assert(all.forall(house => OsmId.of(house.whole).number == tower) && all.map(house => (house.minHeight, house.height)) == ArraySeq((0.0, 38.0), (38.0, 50.0), (38.0, 41.0), (41.0, 65.0)))
    assert(all(0).shape.area == 100 && Math.abs(all(2).shape.area - 100) < 6 && all(0).roof == RoofShape.Flat)
  }

  test("a cap of a tower beside the body of a church gets a shaft, a passage through a house stays open") {
    def between(height: String, tags: (String, String)*): ArraySeq[Building] = {
      val map = new MapSketch
      map.box("building" -> "church", "height" -> "12")(100, 100, 140, 112)
      map.box("building:part" -> "yes", "height" -> height)(100, 100, 112, 112)
      map.box((("building:part" -> "yes") +: tags)*)(112, 100, 118, 112)
      map.box("building:part" -> "yes", "height" -> height)(118, 100, 140, 112)
      map.plan.buildings
    }

    assert(between("12", "min_height" -> "5", "height" -> "12").length == 3)
    assert(between("50", "min_height" -> "30", "height" -> "36").length == 3)
    val shaft = between("12", "min_height" -> "30", "height" -> "40").filter(house => house.shape.contains(115, 106)).sortBy(_.minHeight)
    assert(shaft.map(house => (house.minHeight, house.height)) == ArraySeq((0.0, 30.0), (30.0, 40.0)))
  }

  test("a house with one part keeps the rest of its body") {
    val map = new MapSketch
    map.box("building" -> "yes", "height" -> "30", "building:levels" -> "3")(100, 100, 140, 120)
    map.box("building:part" -> "tower", "height" -> "30")(100, 100, 108, 108)
    val houses = map.plan.buildings

    assert(houses.length == 2)
    assert(houses.map(_.shape.area).sum.round == 800 && houses.exists(house => house.shape.area > 700 && house.height < 20))
  }

  test("a town wall with a ground plan is a wall and no house") {
    val map = new MapSketch
    map.box("building" -> "yes", "barrier" -> "city_wall", "height" -> "10")(20, 100, 220, 102)
    val plan = map.plan
    assert(plan.buildings.isEmpty && plan.rows.map(_.kind).distinct == ArraySeq(RowKind.CityWall))
  }

  test("a height told in centimetres gives way to the levels, and a church of one level keeps its own") {
    val map = new MapSketch
    map.box("building" -> "house", "height" -> "900", "building:levels" -> "3")(100, 100, 110, 110)
    map.box("building" -> "church", "height" -> "90", "building:levels" -> "1")(200, 200, 240, 220)
    val heights = map.plan.buildings.map(_.height).sorted
    assert(heights.length == 2 && heights.head < 15 && heights.last == 90)
  }

  test("a height comes from the tag, then from the levels, then from the neighbours, and never less than a room") {
    val map = new MapSketch
    map.box("building" -> "apartments", "height" -> "21.5 m", "roof:shape" -> "flat")(100, 100, 120, 115)
    map.box("building" -> "apartments", "building:levels" -> "6", "roof:shape" -> "flat")(130, 100, 150, 115)
    map.box("building" -> "apartments", "roof:shape" -> "flat")(160, 100, 180, 115)
    map.box("building" -> "garage")(400, 400, 403, 406)
    map.box("building" -> "yes", "height" -> "7'4\"")(300, 300, 320, 320)
    val houses = map.plan.buildings.sortBy(_.shape.middle.x)

    assert(houses(0).height == 21.5 && Math.abs(houses(1).height - 19.7) < 1e-9)
    assert(houses(2).height > 17 && houses(2).height < 23.5)
    assert(Math.abs(houses(3).height - 2.2352) < 1e-9 && houses(3).eaves > 1)
    assert(houses(4).height > 2 && houses(4).height < 4)
  }

  test("a height that nobody near tells is that of its kind and size in the whole place, and comes from the disk as it went there") {
    val told = ArraySeq.tabulate(20)(i => ToldHouse(GroundPoint(i * 1000, 0), area = if (i < 10) 200 else 1000, BuildingKind.Apartments, walls = if (i < 10) 9 + i * 0.1 else 40 + i * 0.1))
    val file = Files.createTempFile("place", ".walls").nn
    try {
      UsualWalls.of(told, count = 40).write(file)
      val usual = UsualWalls.read(file)
      assert(usual(BuildingKind.Apartments, 250, RoofCustom.usual) == 9.5 && usual(BuildingKind.Apartments, 1000, RoofCustom.usual) == 41.5 && usual(BuildingKind.Apartments, 70, RoofCustom.usual) == 41)
      assert(usual(BuildingKind.House, 100, RoofCustom.usual) == UsualWalls.none(BuildingKind.House, 100, RoofCustom.usual))
    } finally Files.delete(file)
  }

  test("where hardly any house is told the custom of the land goes before them") {
    val map = new MapSketch(GeoPoint.ofDegrees(51.58, -0.188))
    map.box("building" -> "house", "building:levels" -> "4")(100, 100, 110, 110)
    map.box("building" -> "yes")(130, 100, 150, 112)
    val told = ArraySeq.fill(20)(ToldHouse(GroundPoint(0, 0), 240, BuildingKind.Apartments, walls = 13))
    def levels(walls: UsualWalls): Int = new CellReader(walls, MapSketch.ground, BridgeDecks.none, map.middle).read(WorldCell(0, 0, RegionCell.side), map.features(CellRange(0, 0, 0, 0, RegionCell.side))).buildings.maxBy(_.foot.x).levels

    assert(levels(UsualWalls.of(told, count = 1000)) == 2 && levels(UsualWalls.of(told, count = 100)) == 4)
  }

  test("a column that the map has as a house is a monument, with its parts and without the rest of its foot") {
    val map = new MapSketch
    map.box("building" -> "yes", "historic" -> "memorial", "memorial" -> "statue", "height" -> "15")(100, 100, 107, 107)
    map.box("building:part" -> "yes", "height" -> "13")(103, 103, 104, 104)
    map.box("building" -> "yes", "man_made" -> "obelisk", "height" -> "18")(200, 100, 203, 103)
    map.box("building" -> "yes", "historic" -> "monument")(300, 100, 340, 140)
    map.box("building" -> "house", "historic" -> "memorial", "memorial" -> "plaque")(400, 100, 410, 110)
    val found = map.plan.buildings.sortBy(_.foot.x)

    assert(found.map(house => (house.kind, house.height, house.shape.area)).take(2) == ArraySeq((BuildingKind.Monument, 13.0, 1.0), (BuildingKind.Monument, 18.0, 9.0)))
    assert(found.forall(house => (house.kind == BuildingKind.Monument) == (house.foot.x < 250)) && found.take(2).forall(_.levels == 0))
  }

  test("a large old house around its courts has a roof along its wings, a hall of the same size a flat one") {
    val map = new MapSketch(GeoPoint.ofDegrees(45.435, 12.337))
    map.multipolygon("building" -> "yes")(map.box()(100, 100, 160, 160))(map.box()(114, 114, 146, 146))
    map.box("building" -> "yes")(200, 100, 260, 160)
    val Seq(old, hall) = map.plan.buildings.sortBy(_.foot.x): @unchecked

    assert(s"${old.roof} ${old.roofMaterial}" == "Hipped Tiles" && old.roofHeight < 4 && hall.roof == RoofShape.Flat)
  }

  test("works, building sites and railways have grounds of their own") {
    val map = new MapSketch
    for ((landuse, i) <- Vector("industrial", "brownfield", "construction", "railway", "military").zipWithIndex) map.box("landuse" -> landuse)(100 + i * 50, 100, 140 + i * 50, 140)
    assert(map.plan.areas.sortBy(_.shape.middle.x).map(area => s"${RegionGroundKind.of(area.kind)}") == ArraySeq("Industry", "BareGround", "BareGround", "RailwayLand"))
  }

  test("a roof falls across the longer side, or where the map says") {
    val map = new MapSketch
    map.box("building" -> "house", "roof:shape" -> "gabled")(100, 100, 120, 110)
    map.box("building" -> "house", "roof:shape" -> "skillion", "roof:direction" -> "E")(200, 100, 220, 110)
    val houses = map.plan.buildings.sortBy(_.shape.middle.x)

    assert(Math.abs(houses(0).roofFall.x) < 1e-9 && Math.abs(Math.abs(houses(0).roofFall.z) - 1) < 1e-9)
    assert(Math.abs(houses(1).roofFall.x - 1) < 1e-9)
  }

  test("streets know their width, lanes, sides and the nodes where they meet") {
    val streets = InventedTowns.junctions.plan.streets
    val main = streets.find(_.tags.contains("name")).get
    val oneWay = streets.find(street => street.isOneWay && street.kind == StreetKind.Residential).get
    val bridge = streets.find(_.isBridge).get

    assert(main.lanes == 2 && Math.abs(main.width - 6.6) < 1e-9 && main.sidewalk == StreetSides.Both)
    assert(oneWay.width < 5 && oneWay.lanes == 1 && oneWay.nodes.exists(main.nodes.contains))
    assert(bridge.layer == 1 && !bridge.isTunnel)
    assert(streets.count(_.nodes.contains(oneWay.nodes.last)) == 3)
  }

  test("pavement that the map has as a line of its own is not told again by the street, on that side alone") {
    val map = new MapSketch
    map.line("highway" -> "residential")((100, 400), (100, 100))
    map.line("highway" -> "footway", "footway" -> "sidewalk")((106, 400), (106, 100))
    assert(map.plan.streets.find(_.kind == StreetKind.Residential).get.sidewalk == StreetSides.Left)
  }

  test("what is under the ground, indoors or not built is not there") {
    val map = new MapSketch
    map.box("amenity" -> "parking", "parking" -> "underground")(100, 100, 200, 200)
    map.line("highway" -> "corridor", "level" -> "1")((100, 100), (200, 100))
    map.line("highway" -> "construction")((100, 100), (200, 100))
    map.line("waterway" -> "stream", "tunnel" -> "culvert")((100, 100), (200, 100))
    map.box("building" -> "no")(100, 100, 200, 200)
    val plan = map.plan

    assert(plan.areas.isEmpty && plan.streets.isEmpty && plan.waters.isEmpty && plan.buildings.isEmpty)
  }

  test("a stream is a band of water, but not where a river is an area already") {
    val map = new MapSketch
    map.line("waterway" -> "stream", "width" -> "3")((100, 100), (100, 300))
    map.box("natural" -> "water", "water" -> "river")(200, 0, 260, 500)
    map.line("waterway" -> "river")((230, -50), (230, 550))
    val waters = map.plan.waters

    assert(waters.map(_.kind).sortBy(_.ordinal) == Seq(WaterKind.River, WaterKind.Stream))
    assert(Math.abs(waters.find(_.kind == WaterKind.Stream).get.shape.area - 607) < 2)
  }

  test("colours are read as hex and by name, and nonsense is none") {
    def colour(text: String): String = String.valueOf(TagNumbers.colour(Map("c" -> text), "c")).nn

    assert(colour("#fff") == colour("#FFFFFF") && colour("#fff") == LinearColor.white.toString)
    assert(colour("light grey;red") == colour("lightgray") && colour("lightgray") != "null")
    assert(colour("#12") == "null" && colour("nice") == "null")
  }
}
