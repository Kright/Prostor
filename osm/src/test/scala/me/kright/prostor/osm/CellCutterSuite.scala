package me.kright.prostor.osm

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.locationtech.jts.operation.overlayng.OverlayNGRobust
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files

class CellCutterSuite extends AnyFunSuite {
  private val range = CellRange(-1, -1, 0, 0, RegionCell.side)
  private val plans = InventedTowns.town().plans(range)

  test("each house and each tree of a town is in one cell") {
    val whole = InventedTowns.town().features(range)
    val houses = plans.values.toVector.flatMap(_.buildings)

    assert(houses.map(_.id).distinct.length == houses.length)
    assert(houses.map(_.whole).distinct.length == whole.areas.count(area => area.isBuilding && range.contains(RegionCell.at(area.shape.middle))))
    assert(plans.values.map(_.spots.count(_.kind == SpotKind.Tree)).sum == whole.spots.length)
  }

  test("two neighbours have the same border of a river to the bit, and all of it together") {
    val river = plans.toVector.flatMap((cell, plan) => plan.waters.filter(_.kind == WaterKind.River).map(cell -> _))
    val onBorder = for ((cell, water) <- river) yield cell -> water.shape.outline.array.grouped(2).filter(point => point(1) == 0).map(_(0)).toSet

    assert(onBorder.length == 2 && onBorder(0)(1) == onBorder(1)(1) && onBorder(0)(1).size == 2)
    val whole = InventedTowns.town().features(range).areas.find(_.tags.get("water").contains("river")).get.shape.toJts
    assert(Math.abs(river.map((_, water) => water.shape.area).sum - whole.intersection(GroundShape.rectangle(-500, -500, 500, 500).toJts).nn.getArea) < 0.1)
  }

  test("the surface of the streets that two neighbours make is the same along their border, to the vertex") {
    def surface(plan: RegionCell): org.locationtech.jts.geom.Geometry =
      OverlayNGRobust.union(Jts.factory.createMultiPolygon(plan.streets.map(street => street.line.toJts.buffer(street.width / 2, 6).asInstanceOf[org.locationtech.jts.geom.Polygon]).toArray)).nn

    def along(plan: RegionCell, border: GroundShape): Set[(Double, Double)] =
      surface(plan).intersection(border.toJts.getExteriorRing).nn.getCoordinates.nn.map(at => (at.x, at.y)).toSet

    val (north, south) = (plans(WorldCell(-1, -1, RegionCell.side)), plans(WorldCell(-1, 0, RegionCell.side)))
    val strip = GroundShape.rectangle(-500, -1, 0, 1)
    val seen = along(north, strip)
    assert(seen.size > 12 && seen == along(south, strip))
  }

  test("a park with a side along the border of a cell and a wing two cells beyond it is cut") {
    val map = new MapSketch
    map.ring("leisure" -> "park")((-600, 10), (-600, 60), (0, 60), (0, 400), (900, 400), (900, 10))
    val parks = map.plans(CellRange(-2, 0, 1, 0, RegionCell.side)).values.toVector.flatMap(_.areas)

    assert(parks.length == 4 && Math.abs(parks.map(_.shape.area).sum - (900 * 390 + 600 * 50)) < 1e-6)
  }

  test("a wall is cut at the border, once and without a gap, and a line that comes back is in two pieces") {
    val map = new MapSketch
    map.line("barrier" -> "wall", "height" -> "2")((-100, 100), (100, 110), (100, 200), (-100, 200), (-100, 300), (200, 300))
    val walls = map.plans(range)
    val pieces = walls.values.toVector.flatMap(_.rows)

    assert(Math.abs(pieces.map(_.line.length).sum - (200.25 + 90 + 200 + 100 + 300)) < 0.01)
    assert(walls(WorldCell(0, 0, RegionCell.side)).rows.length == 2 && walls(WorldCell(-1, 0, RegionCell.side)).rows.length == 2)
  }

  test("a cell comes from the disk as it went there") {
    val folder = Files.createTempDirectory("cells").nn
    val file = folder.resolve("cell")
    val cutter = new CellCutter(range)
    cutter.add(InventedTowns.town().features(range))
    for ((_, features) <- cutter.result) {
      FeatureFile.write(features, file)
      val read = FeatureFile.read(file)

      def numbers(points: FlatArray[GroundPoint]): Seq[Double] = points.array.toSeq
      assert(read.spots == features.spots)
      assert(read.lines.map(line => (line.id, line.tags, line.nodes.toSeq, numbers(line.line.points))) == features.lines.map(line => (line.id, line.tags, line.nodes.toSeq, numbers(line.line.points))))
      assert(read.areas.map(area => (area.id, area.tags, area.wholeArea, numbers(area.shape.outline), area.shape.holes.map(numbers))) ==
        features.areas.map(area => (area.id, area.tags, area.wholeArea, numbers(area.shape.outline), area.shape.holes.map(numbers))))
    }
    Files.delete(file)
    Files.delete(folder)
  }
}
