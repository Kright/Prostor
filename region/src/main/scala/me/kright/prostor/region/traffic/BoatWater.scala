package me.kright.prostor.region.traffic

import me.kright.prostor.model.CellRange
import me.kright.prostor.region.site.DistanceGrid
import me.kright.prostor.region.{AreaKind, GroundLine, GroundPoint, PointGrid, RegionCell, RegionHeights}

import scala.collection.immutable.ArraySeq

/** Water on which boats go: how far the bank is, or a bridge, which they do not go under.
 *
 * @param wide places in the middle of it, for a boat to begin at */
final class BoatWater(banks: DistanceGrid, val wide: ArraySeq[GroundPoint], heights: RegionHeights) {
  /** metres to the bank, 0 on land */
  def room(x: Double, z: Double): Double = banks.metres(GroundPoint(x, z))

  def height(x: Double, z: Double): Double = heights.water(x, z)
}


object BoatWater {
  /** @param kinds of those who are to sail there: a river that is wide enough for the smallest has none if it is no 50 m wide, unless some of them are for canals */
  def of(cells: CellRange, plans: ArraySeq[RegionCell], heights: RegionHeights, kinds: ArraySeq[BoatKind]): BoatWater = {
    val isOfCanals = kinds.exists(_.room < 6)
    // metres of a square, and from the bank to where a boat may begin
    val (step, leastRoom) = if (isOfCanals) (3.0, 6.0) else (6.0, 26.0)
    val (west, north) = (cells.firstX * RegionCell.side, cells.firstZ * RegionCell.side)
    val side = Math.ceil(Math.max(cells.lastX - cells.firstX + 1, cells.lastZ - cells.firstZ + 1) * RegionCell.side / step).toInt
    val waters = new PointGrid(west + step / 2, north + step / 2, step, side, side)
    for (plan <- plans; water <- plan.waters) waters.fill(water.shape, 1)

    val banks = new DistanceGrid(west, north, side, step)
    for (i <- waters.values.indices if waters.values(i) == 0) banks.mark(i)
    for (plan <- plans) {
      for (street <- plan.streets if plan.decks.carries(street)) line(banks, street.line, street.width / 2)
      for (rail <- plan.rails if rail.isBridge) line(banks, rail.line, 3)
      for (house <- plan.buildings) banks.fill(house.shape)
      for (area <- plan.areas if area.kind == AreaKind.Pier) banks.fill(area.shape)
    }
    banks.spread()
    val wide = for (row <- 0 until side by 4; column <- 0 until side by 4; at = GroundPoint(west + (column + 0.5) * step, north + (row + 0.5) * step) if banks.metres(at) > leastRoom) yield at
    new BoatWater(banks, ArraySeq.from(wide), heights)
  }

  private def line(banks: DistanceGrid, line: GroundLine, reach: Double): Unit =
    for (i <- 0 until line.points.size - 1) banks.line(line.points(i), line.points(i + 1), reach)
}
