package me.kright.prostor.scenery

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{CellRange, HeightMap, WorldCell}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** A city of any size by numbers alone: a grid of streets every 125 m, houses along them, a park here and there, low hills. For measuring how large a city may be. */
object MadeCity {
  /** @param side        metres
   * @param housesInCell from none at the edge to twice as many in the middle */
  def apply(side: Double, housesInCell: Int = 75): Region = {
    val half = Math.ceil(side / 2 / RegionCell.side).toInt
    val cells = CellRange(-half, -half, half - 1, half - 1, RegionCell.side)
    def height(x: Double, z: Double): Double = 100 + 25 * Math.sin(x / 1900) * Math.cos(z / 2300) + 8 * Math.sin(x / 510 + z / 730)
    val ground = HeightMap.around(half * RegionCell.side + 500, cell = 50)(height)
    val heights = new GridHeights(ground, ground, waterLevel = Double.NegativeInfinity)
    new RegionOfCells(s"made of numbers ${side.toInt} $housesInCell", cells, heights)(plan(_, heights, housesInCell, half))
  }

  private def plan(cell: WorldCell, heights: RegionHeights, housesInCell: Int, half: Int): RegionCell = {
    val random = new Random(cell.ix * 7919L + cell.iz)
    val far = Math.hypot(cell.ix, cell.iz) / half
    val count = (2 * housesInCell * Math.max(0, 1 - 0.7 * far)).toInt
    val isPark = random.nextInt(12) == 0
    val houses = for (number <- 0 until (if (isPark) 3 else count)) yield {
      val block = 125.0
      val (column, row) = (random.nextInt(4), random.nextInt(4))
      val (width, depth) = (10 + 14 * random.nextDouble(), 10 + 8 * random.nextDouble())
      val (x, z) = (cell.west + column * block + 12 + random.nextDouble() * (block - 24 - width), cell.north + row * block + 12 + random.nextDouble() * (block - 24 - depth))
      val levels = 2 + random.nextInt(3 + (12 * Math.max(0, 0.6 - far)).toInt)
      val shape = GroundShape.rectangle(x, z, x + width, z + depth)
      val id = ((cell.iz + 1000) * 2000L + cell.ix + 1000) * 4000 + number * 4 + 1
      Building(id, id, shape, shape.middle, BuildingKind.Apartments, height = levels * 3.2, levels, roofFall = GroundPoint(1, 0), isFallGuessed = true)
    }
    val streets = for (i <- 0 until 4; isAlongX <- ArraySeq(true, false)) yield {
      val at = i * 125.0
      val (from, to) = if (isAlongX) (GroundPoint(cell.west, cell.north + at), GroundPoint(cell.east, cell.north + at)) else (GroundPoint(cell.west + at, cell.north), GroundPoint(cell.west + at, cell.south))
      Street(i * 4 + 1, new GroundLine(FlatArray(from, to)), Array(0L, 1L), StreetKind.Residential, width = if (i == 0) 12 else 7, lanes = 2, sidewalk = StreetSides.Both)
    }
    val park = RegionArea(5, GroundShape.of(cell), if (isPark) AreaKind.Park else AreaKind.Residential, 250_000)
    RegionCell(cell, heights, buildings = ArraySeq.from(houses), streets = ArraySeq.from(streets), areas = ArraySeq(park))
  }
}
