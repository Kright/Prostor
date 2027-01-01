package me.kright.prostor.scenery.houses

import me.kright.prostor.model.{CellRange, ColorStream, LinearColor, Mesh, SurfaceStream}
import me.kright.prostor.osm.{InventedTowns, MapSketch}
import me.kright.prostor.region.{Building, BuildingKind, GroundPoint, GroundShape, RegionCell, RoofShape}
import me.kright.prostor.scenery.{CellDetail, RoofStuff}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class HouseMakerSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  private val cells = CellRange(-1, -1, 1, 1, RegionCell.side)
  private val old = InventedTowns.town(3)
  old.box("building" -> "apartments", "building:levels" -> "4", "roof:height" -> "5")(505, 100, 590, 116)
  old.line("barrier" -> "city_wall")((-440, -440), (-440, 380), (-300, 380))
  old.line("barrier" -> "fence")((-140, -80), (-100, -80), (-100, -60))
  old.line("barrier" -> "wall")((-140, -40), (-100, -40))
  private val plans = ArraySeq(InventedTowns.town(1), InventedTowns.town(7), old, InventedTowns.junctions).flatMap(_.plans(cells).values)

  private def made(plan: RegionCell, detail: CellDetail): HouseMesh = {
    val mesh = new HouseMesh(GroundPoint(plan.square.middleX, plan.square.middleZ))
    new HouseMaker(plan, detail, mesh).build()
    mesh
  }

  test("a town is made in all forms, each coarser one of fewer triangles") {
    val counts = CellDetail.values.map(detail => plans.map(made(_, detail).triangleCount).sum)
    assert(counts(0) > 20_000)
    assert(counts(1) < counts(0) && counts(2) < counts(1), counts.mkString(", "))
  }

  test("a wall of an upper layer over a river is left to its bridge, one of the ground stands") {
    for ((layer, isMade) <- ArraySeq("2" -> false, "0" -> true)) {
      val map = new MapSketch
      map.line("waterway" -> "river")((150, 20), (150, 180))
      map.line("barrier" -> "wall", "layer" -> layer)((100, 100), (200, 100))
      assert(made(map.plan, CellDetail.Near).isEmpty != isMade, layer)
    }
  }

  test("a wall is drawn up to a street that crosses it, with a pillar at its end, and nothing of it over the street") {
    val map = new MapSketch
    map.line("barrier" -> "wall", "height" -> "2")((250, 200), (250, 300))
    map.line("highway" -> "service", "width" -> "4")((100, 250), (400, 250))
    val mesh = made(map.plan, CellDetail.Near).mesh("walls")
    val points = (0 until mesh.positions.size).map(mesh.positions(_))
    assert(points.nonEmpty && points.forall(at => Math.abs(at.z) > 2.2))
    assert(points.map(_.y).max > map.plan.heights.land(250, 250) + 2.1)
  }

  test("all points lie over their cell or close to it, and normals are of unit length") {
    for (plan <- plans; detail <- CellDetail.values; house = made(plan, detail) if !house.isEmpty) {
      val mesh: Mesh = house.mesh("houses")
      for (i <- 0 until mesh.positions.size) {
        val point = mesh.positions(i)
        assert(Math.abs(point.x) < RegionCell.side && Math.abs(point.z) < RegionCell.side && point.y > -2 && point.y < 200, s"$point")
        assert(Math.abs(mesh.surface.normal(i).norm - 1) < 1e-3)
      }
    }
  }

  test("a house that begins high up over nothing goes down to the ground, one over another stays") {
    def lowest(others: (Double, Double, Double, Double)*): Double = {
      val map = new MapSketch
      map.box("building" -> "yes", "height" -> "15", "min_height" -> "10")(100, 100, 110, 110)
      for ((west, north, east, south) <- others) map.box("building" -> "yes", "height" -> "10")(west, north, east, south)
      val plan = map.plan
      val mesh = made(plan.copy(buildings = plan.buildings.sortBy(-_.height)), CellDetail.Near).mesh("houses")
      val (x, z) = (105 - plan.square.middleX, 105 - plan.square.middleZ)
      (0 until mesh.positions.size).map(mesh.positions(_)).filter(at => at.x < x && at.x > x - 6 && Math.abs(at.z - z) < 6).map(_.y.toDouble).min
    }
    assert(lowest() < 0.1)
    assert(lowest((110, 100, 120, 110)) > 5)
  }

  test("a part with a guessed roof is flat where others stand on it, and has its slopes where they do not") {
    def highestAtCorner(upper: Boolean): Double = {
      val map = new MapSketch
      map.box("building" -> "yes")(100, 100, 130, 116)
      map.box("building:part" -> "yes", "height" -> "10", "building:levels" -> "2")(100, 100, 130, 116)
      if (upper) map.box("building:part" -> "yes", "min_height" -> "10", "height" -> "13")(112, 106, 116, 110)
      val drawn = map.plan
      val pitched = drawn.buildings.map(part => if (part.minHeight == 0) part.copy(roof = RoofShape.Hipped, roofHeight = 4, isRoofGuessed = true) else part)
      val mesh = made(drawn.copy(buildings = pitched), CellDetail.Near).mesh("houses")
      val (x, z) = (100 - drawn.square.middleX, 100 - drawn.square.middleZ)
      (0 until mesh.positions.size).map(mesh.positions(_)).filter(at => Math.abs(at.x - x) < 1 && Math.abs(at.z - z) < 1).map(_.y.toDouble).max
    }
    assert(highestAtCorner(upper = true) > 9.5)
    assert(highestAtCorner(upper = false) < 7)
  }

  test("a part of a tower reaches a little into the part below it, whether the map leaves a gap between them or not") {
    for (from <- ArraySeq(20, 26)) {
      val map = new MapSketch
      map.box("building" -> "yes", "height" -> "30")(100, 100, 110, 110)
      map.box("building:part" -> "yes", "height" -> "20")(100, 100, 110, 110)
      map.box("building:part" -> "yes", "min_height" -> "20", "height" -> "30", "roof:shape" -> "flat")(102, 102, 108, 108)
      val drawn = map.plan
      val parts = drawn.buildings.map(part => if (part.minHeight > 0) part.copy(minHeight = from) else part.copy(roof = RoofShape.Pyramidal, roofHeight = 8, isRoofGuessed = true))
      val mesh = made(drawn.copy(buildings = parts), CellDetail.Near).mesh("houses")
      val (x, z) = (102 - drawn.square.middleX, 102 - drawn.square.middleZ)
      val lowest = (0 until mesh.positions.size).map(mesh.positions(_)).filter(at => Math.hypot(at.x - x, at.z - z) < 0.1).map(_.y.toDouble).min
      assert(lowest > 18 && lowest < 19.2, s"from $from")
    }
  }

  test("one plan gives the same houses each time") {
    val plan = plans.maxBy(_.buildings.length)
    val (a, b) = (made(plan, CellDetail.Near).mesh("a"), made(plan, CellDetail.Near).mesh("b"))
    assert(a.positions.size == b.positions.size)
    assert((0 until a.positions.size).forall(i => a.positions(i) == b.positions(i) && a.surface.tangent(i) == b.surface.tangent(i)))
  }

  test("what a vertex tells the shader comes back out of the packed direction") {
    val surfaces = SurfaceStream.allocate(1)
    val colors = ColorStream.allocate(1)
    for (surface <- 0 until HouseCode.roofs + RoofStuff.values.length; bay <- 0 until 32 by 3; foot <- FloorKind.values; storey <- 0 until 32; floors <- ArraySeq(0, 1, 5, 64, 126, 127)) {
      HouseCode(LinearColor(0.3, 0.2, 0.1), 7, surface, foot, HouseCode.leastBay + bay * HouseCode.bayStep, HouseCode.leastStorey + storey * HouseCode.storeyStep, floors).write(0, surfaces, colors)
      val way = surfaces.tangent(0)
      val sum = Math.abs(way.x) + Math.abs(way.y) + Math.abs(way.z)
      val (x, y) = (way.x / sum, way.y / sum)
      val (u, v) = if (way.z >= 0) (x, y) else ((1 - Math.abs(y)) * Math.signum(x), (1 - Math.abs(x)) * Math.signum(y))
      val (first, second) = (Math.floor((u + 1) * 2048).toInt, Math.floor((v + 1) * 2048).toInt)
      assert(first == (surface | bay << 5 | foot.ordinal << 10) && second == (storey | floors << 5), s"$surface $bay $foot $storey $floors")
    }
  }

  test("a wall has whole bays between two corners, and none where it is too narrow for a window") {
    val layout = new WallLayout(GroundShape.rectangle(0, 0, 20, 1), usualBay = 3)
    for (i <- 0 until 4) {
      assert(layout.from(i) == 0 && Math.abs(layout.to(i) - Math.round(layout.to(i))) < 1e-9)
      assert(if (layout.bay(i) == 0) true else Math.abs(layout.bay(i) - 20.0 / 7) < 1e-9)
    }
    assert(layout.bay.count(_ == 0) == 2)
  }

  test("a statue, a column and an obelisk without parts stand on their slab as high as the map tells, and all their faces look outwards") {
    for (tags <- ArraySeq(ArraySeq("historic" -> "memorial"), ArraySeq("building" -> "column"), ArraySeq("man_made" -> "obelisk"))) {
      val map = new MapSketch
      map.box((ArraySeq("building" -> "yes", "height" -> "12") ++ tags)*)(100, 100, 104, 104)
      val plan = map.plan
      assert(MonumentMaker.isFor(plan.buildings.head), tags)
      for (detail <- ArraySeq(CellDetail.Near, CellDetail.Middle)) {
        val mesh = made(plan, detail).mesh("monument")
        val (x, z) = (102 - plan.square.middleX, 102 - plan.square.middleZ)
        val points = (0 until mesh.positions.size).map(mesh.positions(_))
        assert(Math.abs(points.map(_.y).max - 12) < 0.01, tags)
        for (i <- points.indices; normal = mesh.surface.normal(i) if normal.y < 0.99) assert((points(i).x - x) * normal.x + (points(i).z - z) * normal.z > 0, tags)
      }
    }
  }

  test("a block in an old town becomes a row of houses of unlike height, and one with a name stays whole") {
    def houses(tags: (String, String)*): ArraySeq[Building] = {
      val map = new MapSketch
      for (i <- 0 until 6) map.box("building" -> "house", "roof:shape" -> "gabled")(300 + 20 * i, 300, 312 + 20 * i, 310)
      map.box((ArraySeq("building" -> "apartments", "building:levels" -> "4") ++ tags)*)(100, 100, 190, 113)
      HousesApart.of(map.plan).filter(_.kind == BuildingKind.Apartments)
    }
    val row = houses()
    assert(row.length >= 4)
    assert(row.map(_.eaves).distinct.length == row.length)
    assert(houses("name" -> "The Block").length == 1)
  }
}
