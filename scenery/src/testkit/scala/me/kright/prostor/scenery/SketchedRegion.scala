package me.kright.prostor.scenery

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** A square kilometre that is nowhere, with something of each kind that a region may have, as plain data: two streets that cross, a river with a bridge over it, houses of all kinds with roofs of all shapes, a strip of each kind of ground. */
object SketchedRegion {
  private val cells = CellRange(-1, -1, 0, 0, RegionCell.side)
  private val (ofRiver, farther) = (GroundShape.rectangle(300, -500, 360, 500), 700.0)

  def withAll: Region = {
    val heights = RegionHeights.of(cells, at => 30 + 6 * Math.sin(at.x / 170) * Math.cos(at.z / 130), waters)
    val bare = for (square <- cells.cells) yield cellOf(square, heights)
    val decks = BridgeDecks.of(ArraySeq.from(bare), heights)
    val made = bare.map(cell => cell.square -> cell.copy(decks = decks)).toMap
    new RegionOfCells("sketched", cells, heights, GeoPoint.ofDegrees(50, 14))(made(_))
  }

  private def waters: ArraySeq[RegionWater] = ArraySeq(RegionWater(id(1), ofRiver, WaterKind.River), RegionWater(id(2), GroundShape.rectangle(-140, -140, -100, -110), WaterKind.Lake))

  /** as those of a map, whose last two bits are the kind of the thing */
  private def id(number: Int): Long = number * 4L + 1

  private def line(points: (Double, Double)*): GroundLine = new GroundLine(FlatArray.from(ArraySeq.from(points).map((x, z) => GroundPoint(x, z))))

  private def cellOf(square: WorldCell, heights: RegionHeights): RegionCell = {
    val whole = GroundShape.of(square)
    def cut(shape: GroundShape): ArraySeq[GroundShape] = GroundShape.of(shape.toJts.intersection(whole.toJts).nn)
    val houses = buildings
    RegionCell(square, heights,
      buildings = houses.filter(house => square.contains(house.foot.x, house.foot.z)),
      streets = streets,
      rails = ArraySeq(Rail(id(40), line((-farther, 250), (farther, 250)), Array(41L, 42L), RailKind.values(0))),
      areas = areas.flatMap(area => cut(area.shape).map(shape => area.copy(shape = shape))),
      waters = waters.flatMap(water => cut(water.shape).map(shape => water.copy(shape = shape))),
      rows = rows.flatMap(row => row.line.within(square).map(line => row.copy(line = line))),
      spots = spots.filter(spot => square.contains(spot.place.x, spot.place.z)),
      footprints = houses.map(_.shape))
  }

  private def streets: ArraySeq[Street] = ArraySeq(
    Street(id(10), line((-farther, 0), (0, 0), (280, 0)), Array(1L, 2L, 3L), StreetKind.Secondary, width = 9, lanes = 2, sidewalk = StreetSides.Both),
    Street(id(11), line((280, 0), (380, 0)), Array(3L, 4L), StreetKind.Secondary, width = 9, lanes = 2, sidewalk = StreetSides.Both, layer = 1, isBridge = true),
    Street(id(12), line((380, 0), (farther, 0)), Array(4L, 5L), StreetKind.Secondary, width = 9, lanes = 2, sidewalk = StreetSides.Both),
    Street(id(13), line((0, -farther), (0, 0), (0, farther)), Array(6L, 2L, 7L), StreetKind.Residential, width = 6, lanes = 2, sidewalk = StreetSides.Both),
    Street(id(14), line((-farther, -300), (0, -300)), Array(8L, 9L), StreetKind.Path, width = 1.5, lanes = 0, surface = StreetSurface.values.last))

  private def buildings: ArraySeq[Building] = {
    val (kinds, roofs) = (BuildingKind.values, RoofShape.values)
    ArraySeq.tabulate(4 * kinds.length * 2) { i =>
      val (kind, roof) = (kinds(i % kinds.length), roofs(i % roofs.length))
      val (west, north) = (20 + 22.0 * (i % 12), 20 + 32.0 * (i / 12))
      val shape = GroundShape.rectangle(west, north, west + 14, north + 11 + i % 5)
      val levels = kind.usualLevels
      val roofHeight = if (roof == RoofShape.Flat) 0.0 else 4.0
      Building(id(100 + i), id(100 + i), shape, shape.middle, kind, height = levels * kind.levelHeight + roofHeight, levels, roof = roof, roofHeight = roofHeight, roofFall = GroundPoint(0, 1),
        roofMaterial = if (i % 3 == 0) RoofMaterial.values(i % RoofMaterial.values.length) else null, material = if (i % 4 == 0) WallMaterial.values(i % WallMaterial.values.length) else null)
    }
  }

  /** strips from the west to the east, each 40 m deep, and a field */
  private def areas: ArraySeq[RegionArea] =
    ArraySeq.from(AreaKind.values).filter(_ != AreaKind.Bridge).zipWithIndex.map((kind, i) => area(200 + i, GroundShape.rectangle(-480 + 23.0 * (i % 10), -480 + 45.0 * (i / 10), -460 + 23.0 * (i % 10), -440 + 45.0 * (i / 10)), kind)) ++
      ArraySeq(area(260, GroundShape.rectangle(-490, 20, -20, 240), AreaKind.Farmland), area(261, GroundShape.rectangle(20, -480, 280, -260), AreaKind.Wood), area(262, GroundShape.rectangle(20, -240, 280, -20), AreaKind.Park))

  private def area(number: Int, shape: GroundShape, kind: AreaKind): RegionArea = RegionArea(id(number), shape, kind, shape.area)

  private def rows: ArraySeq[RegionRow] =
    ArraySeq.from(RowKind.values).zipWithIndex.map((kind, i) => RegionRow(id(300 + i), line((-450, 270 + 20.0 * i), (-250, 275 + 20.0 * i)), kind, kind.usualHeight))

  private def spots: ArraySeq[RegionSpot] =
    ArraySeq.from(SpotKind.values).zipWithIndex.map((kind, i) => RegionSpot(id(400 + i), GroundPoint(-200 + 9.0 * i, 300 + 20.0 * (i % 5)), kind))
}
