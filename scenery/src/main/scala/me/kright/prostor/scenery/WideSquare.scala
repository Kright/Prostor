package me.kright.prostor.scenery

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.{HeightMap, Placement, WorldCell}
import me.kright.prostor.region.*
import me.kright.prostor.scenery.around.*

import scala.collection.immutable.ArraySeq

/** A square that is drawn as a whole and not by cells: one of 2 km and more in the region or at its border, or one of 500 m and more beside it. What several layers ask of it is reckoned once, for the first; for one thread.
 *
 * @param land   around the region
 * @param isNear the eye may stand in it: its trees are to be plants */
final class WideSquare(val square: WorldCell, val region: Region, val land: LandAround, val isNear: Boolean = false) {
  import WideSquare.*
  import square.{north, side, west}

  /** Whether the region tells what is there; else [[land]] does. */
  val hasCells: Boolean = region.hasCells(square)
  /** those of the region */
  def cells: ArraySeq[WorldCell] = ArraySeq.from(square.cells(RegionCell.side).filter(cell => region.cells.contains(cell) && !region.isOpenSea(cell)))

  /** where its models stand */
  val place: Placement = Placement.at(square.middleX, 0, square.middleZ)

  /** What is there. From afar several points are one texel of the picture. */
  lazy val map: LandMap = {
    val points = if (hasCells && side >= 16_000) 2 * LandSurface.points else LandSurface.points
    val step = side / points
    val map = new LandMap(west + step / 2, north + step / 2, step, points, points)
    fill(map)
    map
  }

  /** Writes into all points of a map what is there. */
  def fill(map: LandMap): Unit = {
    val (east, south) = (map.x + (map.columns - 1) * map.step, map.z + (map.rows - 1) * map.step)
    if (!hasCells || !region.cells.contains(map.x, map.z) || !region.cells.contains(east, south)) land.fill(map)
    if (hasCells) {
      val along = Math.clamp(Integer.highestOneBit(Math.ceil(GroundMap.side / map.step).toInt), 16, GroundMap.most)
      val (first, last) = (WorldCell.at(map.x, map.z, GroundMap.side), WorldCell.at(east, south, GroundMap.side))
      for (iz <- first.iz to last.iz; ix <- first.ix to last.ix; block = WorldCell(ix, iz, GroundMap.side) if region.hasCells(block)) {
        val known = region.groundMap(block, along)
        for (row <- FastRange(map.rowFrom(block.north), map.rowFrom(block.south)); column <- FastRange(map.columnFrom(block.west), map.columnFrom(block.east))) {
          val use = LandUse.of(known.at(map.x + column * map.step, map.z + row * map.step))
          if (use != null) map(column, row) = use
        }
      }
    }
  }

  private lazy val heights: RegionHeights = region.heights.coarser(side / LandSurface.points)

  /** of the ground, or of the water where it is higher */
  def height(x: Double, z: Double): Double =
    if (hasCells && region.cells.contains(x, z)) heights.seen(x, z) else land.seen(x, z)

  def normal(x: Double, z: Double, step: Double): Pga3dVector =
    Pga3dVector(height(x - step, z) - height(x + step, z), 2 * step, height(x, z - step) - height(x, z + step)).normalizedByNorm

  /** the ground as it is drawn where [[hasCells]] */
  lazy val relief: HeightMap = {
    val step = side / WideSquare.net
    val heights = ArrayView2dFlat[Double](WideSquare.net + 1, WideSquare.net + 1)
    for (row <- FastRange(WideSquare.net + 1); column <- FastRange(WideSquare.net + 1)) heights(row, column) = height(west + column * step, north + row * step)
    new HeightMap(west, north, step, heights)
  }

  // what is invented where the region tells nothing

  lazy val quarters: LandQuarters = new LandQuarters(land)
  lazy val ground: LandGround = new LandGround(west, north, side, land)
  /** the houses of the towns around the region */
  lazy val town: Option[RegionCell] =
    if (side > farthestHouses || !map.has(LandUse.Town) && !map.has(LandUse.Works)) None
    else {
      val heights = if (hasCells) relief else ground.heights
      Some(new LandHouses(quarters, map, new GridHeights(heights, heights, waterLevel = Double.NegativeInfinity), west, north, side, kept = Math.clamp(1800 / side, 0.3, 1.0)).plan)
    }
  lazy val planting: LandPlanting = new LandPlanting(map, quarters, town.fold(ArraySeq.empty[Building])(_.buildings), west, north, side)
}


object WideSquare {
  /** metres along a side; in wider ones houses are a colour of the ground */
  inline val farthestHouses = 4000.0
  /** squares of the ground along a side */
  inline val net = 64
}
