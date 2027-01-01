package me.kright.prostor.osm

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

class MapFieldsSuite extends AnyFunSuite {
  private def house(tags: (String, String)*): Building = {
    val map = new MapSketch
    map.box(tags*)(100, 100, 112, 110)
    map.plan.buildings.head
  }

  private def street(tags: (String, String)*): Street = {
    val map = new MapSketch
    map.line(tags*)((100, 100), (200, 100))
    map.plan.streets.head
  }

  private def spot(tags: (String, String)*): RegionSpot = {
    val map = new MapSketch
    map.spot(100, 100, tags*)
    map.plan.spots.head
  }

  private def row(tags: (String, String)*): RegionRow = {
    val map = new MapSketch
    map.line(tags*)((100, 100), (140, 100))
    map.plan.rows.head
  }

  test("a street of which the map tells its kind alone has the fields of one that is made by hand") {
    val told = street("highway" -> "residential")
    val line = new GroundLine(FlatArray(GroundPoint(100, 100), GroundPoint(200, 100)))
    val made = Street(told.id, line, told.nodes, StreetKind.Residential, told.width, lanes = 2, sidewalk = StreetSides.Both, tags = told.tags)
    assert(told.productIterator.sameElements(made.copy(line = told.line).productIterator))
  }

  test("a house of which the map tells its kind alone says that its roof is a guess, and nothing else") {
    val told = house("building" -> "house")
    assert(told.isRoofGuessed && told.isFallGuessed && told.isRoofMaterialGuessed && told.material == null && told.role == null && told.yearBuilt == 0 && told.name.isEmpty)
    val known = house("building" -> "house", "roof:shape" -> "gabled", "roof:direction" -> "N", "roof:material" -> "slate", "building:material" -> "brick", "start_date" -> "1890-05", "name" -> "Mill")
    assert(!known.isRoofGuessed && !known.isFallGuessed && !known.isRoofMaterialGuessed && known.material == WallMaterial.Brick && known.yearBuilt == 1890 && known.name == "Mill")
  }

  test("steel that does not rust is found among several materials that the map tells") {
    assert(house("building" -> "yes", "building:material" -> "concrete", "facade:material" -> "stainless_steel").material == WallMaterial.StainlessSteel)
  }

  test("what is to be defended goes before the palace, and a church is neither") {
    assert(house("building" -> "castle").role == BuildingRole.Palace)
    assert(house("building" -> "castle", "castle_type" -> "defensive").role == BuildingRole.Fort)
    assert(house("building" -> "church", "historic" -> "manor").role == null)
    assert(house("building" -> "garages").role == BuildingRole.Garages)
    assert(house("building" -> "yes", "man_made" -> "obelisk", "height" -> "20").role == BuildingRole.Obelisk)
  }

  test("a limit is m/s, in miles too, and 0 where a sign tells no number") {
    assert(Math.abs(street("highway" -> "primary", "maxspeed" -> "50").speedLimit - 13.89) < 0.01)
    assert(Math.abs(street("highway" -> "primary", "maxspeed" -> "30 mph").speedLimit - 13.41) < 0.01)
    assert(street("highway" -> "primary", "maxspeed" -> "walk").speedLimit == 0)
  }

  test("a street closed to cars is open to feet, one with a gate is for nobody") {
    assert(street("highway" -> "residential", "motor_vehicle" -> "no").access == StreetAccess.FeetAlone)
    assert(street("highway" -> "service", "access" -> "private").access == StreetAccess.Nobody)
  }

  test("cars stand on the side that the map tells, and of the other nothing is known") {
    val told = street("highway" -> "residential", "parking:left" -> "diagonal")
    assert(told.parkingLeft == StreetParking.Across && told.parkingRight == null)
    val none = street("highway" -> "residential", "parking:both" -> "no")
    assert(none.parkingLeft == StreetParking.Nowhere && none.parkingRight == StreetParking.Nowhere)
  }

  test("a street is wider by all who stand at its kerbs, told by one tag for both sides or by one for each") {
    val alone = street("highway" -> "residential", "lanes" -> "2").width
    def wider(parking: (String, String)*): Double = street((Seq("highway" -> "residential", "lanes" -> "2") ++ parking)*).width - alone

    assert(wider("parking:both" -> "lane") == wider("parking:left" -> "lane", "parking:right" -> "lane") && Math.abs(wider("parking:both" -> "lane") - 4.2) < 1e-9)
    assert(Math.abs(wider("parking:left" -> "diagonal", "parking:right" -> "half_on_kerb") - 6.6) < 1e-9 && Math.abs(wider("parking:lane:right" -> "parallel") - 2.1) < 1e-9)
    assert(wider("parking:both" -> "no") == 0)
  }

  test("a layer between two others is one, for a street, an area and a wall") {
    val map = new MapSketch
    map.box("man_made" -> "bridge", "layer" -> "1.5")(100, 100, 120, 120)
    assert(map.plan.areas.head.layer == 1 && street("highway" -> "primary", "bridge" -> "yes", "layer" -> "1.5").layer == 1 && row("barrier" -> "wall", "layer" -> "1.5").isOnBridge)
  }

  test("half of the lanes go against the line, or as many as the map tells, and none in a one-way street") {
    assert(street("highway" -> "primary", "lanes" -> "4").lanesAgainst == 2)
    assert(street("highway" -> "primary", "lanes" -> "4", "lanes:backward" -> "1").lanesAgainst == 1)
    assert(street("highway" -> "primary", "lanes" -> "4", "lanes:backward" -> "4").lanesAgainst == 2)
    assert(street("highway" -> "primary", "lanes" -> "3", "oneway" -> "yes", "lanes:backward" -> "1").lanesAgainst == 0)
  }

  test("a residential street of one lane each way has a line where the map tells of paint or of lanes, any other but where it tells of none") {
    def isMarked(kind: String, tags: (String, String)*): Boolean = street(("highway" -> kind) +: tags*).hasMarkedLanes
    assert(!isMarked("residential") && isMarked("residential", "lanes" -> "2") && isMarked("residential", "lane_markings" -> "yes"))
    assert(!isMarked("residential", "lanes" -> "2", "lane_markings" -> "no") && !isMarked("residential", "lanes" -> "1"))
    assert(isMarked("tertiary") && !isMarked("tertiary", "lane_markings" -> "no") && !isMarked("living_street", "lanes" -> "2"))
  }

  test("a roundabout is a ring and one-way, whatever its way says") {
    val ring = street("highway" -> "secondary", "junction" -> "roundabout")
    assert(ring.isRoundabout && ring.isOneWay)
    assert(!street("highway" -> "secondary", "oneway" -> "yes").isRoundabout)
  }

  test("a crossing without a word of its paint is unknown, not unmarked") {
    assert(spot("highway" -> "crossing").crossing == null)
    assert(spot("highway" -> "crossing", "crossing" -> "unmarked").crossing == CrossingPaint.Unmarked)
    assert(spot("highway" -> "crossing", "crossing" -> "traffic_signals").crossing == CrossingPaint.Zebra)
    assert(spot("highway" -> "crossing", "crossing:markings" -> "dashes").crossing == CrossingPaint.Dots)
  }

  test("a bridge with arches is of stone unless the map says steel") {
    assert(street("highway" -> "primary", "bridge" -> "yes").bridge == null)
    assert(street("highway" -> "primary", "bridge" -> "yes", "bridge:structure" -> "arch").bridge == BridgeStructure.StoneArches)
    assert(street("highway" -> "primary", "bridge" -> "yes", "bridge:structure" -> "arch", "material" -> "steel").bridge == BridgeStructure.Arches)
  }

  test("a light stands at a node of its street by its id, and a sign has a heading in radians") {
    val map = new MapSketch
    map.line("highway" -> "primary")((100, 100), (200, 100), (300, 100))
    map.spot(200, 100, "highway" -> "traffic_signals", "traffic_signals:direction" -> "backward")
    val plan = map.plan
    assert(plan.streets.head.nodes.contains(plan.spots.head.id) && plan.spots.head.direction == LineDirection.Backward)
    assert(Math.abs(spot("amenity" -> "bench", "direction" -> "90").heading - Math.PI / 2) < 1e-12 && spot("amenity" -> "bench").heading.isNaN)
  }

  test("a tree has its height and its species where the map tells them, and a stop without a word of its shelter leaves it open") {
    val tree = spot("natural" -> "tree", "height" -> "12", "species" -> "Tilia cordata", "leaf_type" -> "broadleaved")
    assert(tree.height == 12 && tree.species == "Tilia cordata" && tree.leaves == LeafKind.Broad)
    assert(spot("natural" -> "tree", "height" -> "400").height == 0)
    assert(spot("highway" -> "bus_stop").hasShelter == null && !spot("highway" -> "bus_stop", "shelter" -> "no").hasShelter.nn)
  }

  test("a fence of a kind that is not known is of metal, one of which nothing is told is unknown") {
    assert(row("barrier" -> "fence").material == null && row("barrier" -> "fence", "fence_type" -> "railing").material == RowMaterial.Metal)
    assert(row("barrier" -> "wall", "material" -> "brick").material == RowMaterial.Brick)
    assert(row("barrier" -> "wall").isHeightGuessed && !row("barrier" -> "wall", "height" -> "2").isHeightGuessed)
    assert(row("barrier" -> "wall", "layer" -> "1").isOnBridge)
  }

  test("an id is told back as the map has it") {
    for (kind <- OsmKind.values; number <- Seq(1L, 123L, 13_000_000_000L)) assert(OsmId.of(OsmId(kind, number).code) == OsmId(kind, number))
  }
}
