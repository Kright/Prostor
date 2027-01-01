package me.kright.prostor.region

import me.kright.prostor.model.{CellRange, WorldCell}

/** A region whose cells are made by a function, as those of a tool that has cells of its own; `make` is called by any thread, for a cell of `cells` alone. */
final class RegionOfCells(override val key: String, override val cells: CellRange, override val heights: RegionHeights, override val middle: GeoPoint | Null = null)(make: WorldCell => RegionCell) extends Region {
  override def cell(at: WorldCell): RegionCell = if (cells.contains(at)) make(at) else RegionCell(at, heights)

  override def attribution: String = ""
}
