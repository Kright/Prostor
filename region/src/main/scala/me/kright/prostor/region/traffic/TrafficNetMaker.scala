package me.kright.prostor.region.traffic

import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.region.{AreaKind, GroundShape, Region, RegionCell}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Makes the nets around a place of a city, which may be too large for one: some 20 ms for each cell that the one before did not have. One thread at a time. */
final class TrafficNetMaker(region: Region, isLeftHand: Boolean, boats: ArraySeq[BoatKind]) {
  import TrafficNetMaker.*

  private val plans = mutable.HashMap.empty[WorldCell, RegionCell]

  /** the cells for who stands at `cell`; null beyond the city */
  def around(cell: WorldCell): CellRange | Null =
    CellRange(cell.ix - reach, cell.iz - reach, cell.ix + reach, cell.iz + reach, RegionCell.side).common(region.cells)

  def make(cells: CellRange): TrafficNets = {
    plans.filterInPlace((cell, _) => cells.contains(cell))
    val streets = new TrafficNetBuilder(cells, region.heights, isLeftHand)
    val tracks = new TrafficNetBuilder(cells, region.heights, isLeftHand, sharpest = 0.75)
    val lines = new TrafficNetBuilder(cells, region.heights, isLeftHand, sharpest = 0.9, stopsAtEnds = true)
    val paths = new TrafficNetBuilder(cells, region.heights, isLeftHand, isOnFoot = true)
    val here = cells.cells.sortBy(cell => (cell.iz, cell.ix)).map(cell => plans.getOrElseUpdate(cell, streetsOf(region.cell(cell))))
    for (plan <- here) {
      streets.add(plan)
      tracks.addTracks(plan)
      paths.addPaths(plan)
    }
    lines.addLines(here)
    new TrafficNets(cells, streets.result(), tracks.result(), lines.result(), paths.result(),
      BoatWater.of(cells, here, region.heights, boats))
  }
}


private object TrafficNetMaker {
  /** cells to each side */
  private inline val reach = 5

  /** without all that is large in it; of houses and grounds what stands in water or on a square */
  private def streetsOf(plan: RegionCell): RegionCell = {
    def isInWater(shape: GroundShape): Boolean = plan.waters.exists(_.shape.contains(shape.outline(0).x, shape.outline(0).z))
    val squares = plan.areas.filter(SquarePaths.isWide)
    def isOnSquare(shape: GroundShape): Boolean = squares.exists(square => square.shape.toJts.intersects(shape.toJts))
    plan.copy(buildings = plan.buildings.filter(house => isInWater(house.shape) || isOnSquare(house.shape)), areas = plan.areas.filter(area => area.kind == AreaKind.Pier) ++ squares, rows = ArraySeq.empty, footprints = ArraySeq.empty)
  }
}
