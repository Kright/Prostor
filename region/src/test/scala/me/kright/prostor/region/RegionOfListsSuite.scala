package me.kright.prostor.region

import me.kright.prostor.model.WorldCell
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class RegionOfListsSuite extends AnyFunSuite {
  private def at(x: Double, z: Double): GroundPoint = GroundPoint(x, z)
  private val house = Building.of(GroundShape.rectangle(20, 20, 32, 30), levels = 2)
  private val main = Street.of(GroundLine.of(at(-300, 0), at(300, 0)), StreetKind.Secondary, name = "Main")

  private def cellsOf(region: Region): ArraySeq[RegionCell] = region.cells.cells.map(region.cell)
  private def streetsOf(region: Region): ArraySeq[Street] = cellsOf(region).flatMap(_.streets)
  private def nodesAt(region: Region, place: GroundPoint): Set[(street: Long, node: Long)] =
    streetsOf(region).flatMap(street => (0 until street.line.points.size).filter(i => (street.line.points(i) - place).length < 0.1).map(i => (street = street.id, node = street.nodes(i)))).toSet
  private def words(make: => Any): String = intercept[IllegalArgumentException](make).getMessage.nn

  test("a list of one house is a region of one cell with all that is usual of the house") {
    val region = Region.of("yard", buildings = ArraySeq(house))
    val made = region.cell(WorldCell(0, 0, RegionCell.side)).buildings.head
    assert(region.cells.columns == 1 && region.cells.rows == 1 && region.middle == null)
    assert(made.id == house.id && made.levels == 2 && made.roof == RoofShape.Gabled && made.height > made.eaves + 1 && Math.abs(made.eaves - 6.3) < 1e-9 && made.foot == at(26, 25))
  }

  test("streets that share a point, cross, or end on another have one node there") {
    val shared = Street.of(GroundLine.of(at(300, 0), at(300, 200)))
    val crossing = Street.of(GroundLine.of(at(100, -100), at(100, 100)))
    val ending = Street.of(GroundLine.of(at(-100, 0.02), at(-100, 90)))
    val region = Region.of("cross", ArraySeq(main, shared, crossing, ending))
    for ((place, other) <- ArraySeq(at(300, 0) -> shared, at(100, 0) -> crossing, at(-100, 0) -> ending)) {
      val nodes = nodesAt(region, place)
      assert(nodes.map(_.street) == Set(main.id, other.id) && nodes.map(_.node).size == 1, s"at $place: $nodes")
    }
    val marks = RoadMarks.of(region.cell(WorldCell(0, 0, RegionCell.side)), region.cell(WorldCell(0, 0, RegionCell.side)).streets, PaintCustom(isLeftHand = false, hasYellow = false))
    assert(marks.nonEmpty)
  }

  test("a street over a bridge meets nothing under it, and goes on where it ends") {
    val under = Street.of(GroundLine.of(at(0, -200), at(0, 200)))
    val over = Street.of(GroundLine.of(at(-60, 0), at(60, 0)), StreetKind.Secondary, bridge = BridgeStructure.Beams)
    val (before, after) = (Street.of(GroundLine.of(at(-300, 0), at(-60, 0)), StreetKind.Secondary), Street.of(GroundLine.of(at(60, 0), at(300, 0)), StreetKind.Secondary))
    val region = Region.of("bridge", ArraySeq(under, before, over, after))
    assert(nodesAt(region, at(0, 0)).isEmpty)
    assert(nodesAt(region, at(-60, 0)).map(_.node).size == 1 && nodesAt(region, at(-60, 0)).size == 2)
    val decks = region.cell(WorldCell(0, 0, RegionCell.side)).decks
    assert(decks.spans.length == 1 && decks.carries(over))
  }

  test("a cell knows of a street in the next one as much as that one, to the bit") {
    val region = Region.of("two", ArraySeq(Street.of(GroundLine.curved(ArraySeq(at(-400, -30), at(-20, 40), at(420, -10))))))
    val (west, east) = (region.cell(WorldCell(-1, 0, RegionCell.side)).streets.head, region.cell(WorldCell(0, 0, RegionCell.side)).streets.head)
    val common = west.nodes.toSet.intersect(east.nodes.toSet)
    assert(common.size > 10)
    for (node <- common) assert(west.line.points(west.nodes.indexOf(node)) == east.line.points(east.nodes.indexOf(node)))
  }

  test("a street has no pavement of its own where a sidewalk is told beside it") {
    val sidewalk = Street.of(GroundLine.of(at(-300, 7), at(300, 7)), StreetKind.Sidewalk)
    assert(main.sidewalk == StreetSides.Both)
    assert(streetsOf(Region.of("walk", ArraySeq(main, sidewalk))).filter(_.id == main.id).forall(_.sidewalk == StreetSides.Left))
  }

  test("a crossing and a light on a street stand at a node of it") {
    val region = Region.of("light", ArraySeq(main), spots = ArraySeq(RegionSpot.of(at(50, 0), SpotKind.Crossing), RegionSpot.of(at(80, 12), SpotKind.Tree)))
    val spots = cellsOf(region).flatMap(_.spots)
    assert(nodesAt(region, at(50, 0)).map(_.node) == Set(spots.find(_.kind == SpotKind.Crossing).get.id))
    assert(nodesAt(region, at(80, 0)).isEmpty)
  }

  test("areas are cut along cells, the largest first, whatever the order of the list") {
    val (field, square) = (RegionArea.of(GroundShape.rectangle(-100, -100, 100, 100), AreaKind.Farmland), RegionArea.of(GroundShape.rectangle(-20, -20, 20, 20), AreaKind.Square))
    for (areas <- ArraySeq(ArraySeq(field, square), ArraySeq(square, field))) {
      val cells = cellsOf(Region.of("areas", areas = areas))
      assert(cells.length == 4 && cells.forall(_.areas.map(_.kind) == ArraySeq(AreaKind.Farmland, AreaKind.Square)))
      assert(Math.abs(cells.flatMap(_.areas).map(_.shape.area).sum - 40_000 - 1600) < 1)
    }
  }

  test("a house near a border is told to the cell beside it, and stands in one") {
    val near = Building.of(GroundShape.rectangle(-30, 10, -10, 30))
    val region = Region.of("border", ArraySeq(main), ArraySeq(near, house))
    val east = region.cell(WorldCell(0, 0, RegionCell.side))
    assert(east.buildings.map(_.id) == ArraySeq(house.id) && east.footprints.length == 2 && east.housesBeside.map(_.middle) == ArraySeq(near.foot))
  }

  test("the ground is as a program tells it, a lake lies in it and a sea at 0") {
    def ground(place: GroundPoint): Double = 12 + 0.02 * place.x
    val (lake, sea) = (RegionWater.of(GroundShape.rectangle(-100, -100, -40, -20)), RegionWater.of(GroundShape.rectangle(-250, 200, 250, 500), WaterKind.Sea))
    val heights = Region.of("wet", waters = ArraySeq(lake, sea), ground = ground).heights
    for (x <- 0 to 200 by 40; z <- -200 to 100 by 60) assert(Math.abs(heights.land(x, z) - ground(at(x, z))) < 0.01, s"at $x, $z")
    assert(Math.abs(heights.water(-70, -60) - 9) < 0.15 && heights.bed(-70, -60) < 7 && heights.land(-105, -60) >= 9.9)
    assert(heights.water(0, 400) == 0 && heights.bed(0, 400) < -3)
  }

  test("a short river falls with its valley") {
    val river = RegionWater.along(GroundLine.of(at(0, -200), at(0, 200)))
    val heights = Region.of("valley", waters = ArraySeq(river), ground = place => 20 - 0.05 * place.z + 0.1 * Math.abs(place.x)).heights
    assert(heights.water(0, -180) > heights.water(0, 180) + 8)
    for (z <- -150 to 150 by 50) assert(heights.water(0, z) < heights.land(20, z) - 0.5 && heights.water(0, z) > heights.bed(0, z) + 0.5, z)
  }

  test("other lists or another ground have another key, the same ones the same") {
    def key(buildings: ArraySeq[Building] = ArraySeq(house), ground: GroundPoint => Double = _ => 5): String = Region.of("yard", buildings = buildings, ground = ground).key
    assert(key() == key() && key().startsWith("yard "))
    assert(Set(key(), key(ArraySeq(house.copy(name = "inn"))), key(ground = place => 5 + place.x * 0.001), key(ArraySeq(house.copy(colour = me.kright.prostor.model.LinearColor.white)))).size == 4)
  }

  test("mistakes are told in words that name the thing") {
    assert(words(GroundShape.of(ArraySeq(at(0, 0), at(10, 10), at(10, 0), at(0, 10)))).contains("crosses or touches itself at 5.0, 5.0"))
    assert(words(GroundShape.of(ArraySeq(at(0, 0), at(10, 10)))).contains("three at least"))
    assert(words(GroundLine.of(at(3, 4))).contains("a line needs two points at least, and has one, at 3.0, 4.0"))
    val inn = house.copy(id = 7, whole = 7, name = "The Inn")
    assert(words(Region.of("a", buildings = ArraySeq(house, inn))).contains("house 'The Inn'") && words(Region.of("a", buildings = ArraySeq(house, inn))).contains("in one place"))
    assert(words(Region.of("a", buildings = ArraySeq(house, house))).contains("have one id"))
    assert(words(Region.of("a", buildings = ArraySeq(house.copy(foot = at(0, 900))))).contains("has its foot at"))
    assert(words(Region.of("a", buildings = ArraySeq(house.copy(shape = new GroundShape(me.kright.gametools.flatarray.FlatArray(at(0, 0), at(9, 0), at(9, 9))))))).contains("clockwise"))
    assert(words(Region.of("a", ArraySeq(main, main))).contains("'Main'"))
    assert(words(Region.of("a")).contains("nothing in it"))
    assert(words(Region.of("a", ArraySeq(Street.of(GroundLine.of(at(500_000, 0), at(500_010, 0)))))).contains("GeoFrame"))
    assert(words(Region.of("a", ArraySeq(main), ground = _ => Double.NaN)).contains("NaN m high"))
    assert(words(Region.of("a", waters = ArraySeq(RegionWater.of(GroundShape.rectangle(0, 0, 50, 50))), heights = RegionHeights.level(3))).contains("a lake at"))
  }

  test("parts of one house may stand in one place") {
    val tower = Building.of(GroundShape.rectangle(24, 22, 28, 26), height = 20, roof = RoofShape.Pyramidal).copy(whole = house.id, foot = house.foot)
    val cell = Region.of("parts", buildings = ArraySeq(house, tower)).cell(WorldCell(0, 0, RegionCell.side))
    assert(cell.buildings.length == 2 && cell.footprints.length == 1 && Math.abs(cell.footprints.head.area - 120) < 0.1)
  }
}
