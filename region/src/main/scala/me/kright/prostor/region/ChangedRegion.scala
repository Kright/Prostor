package me.kright.prostor.region

import me.kright.prostor.model.{CellRange, WorldCell}

/** Another region, but for what a function makes of its cells. */
private[region] final class ChangedRegion(of: Region, override val key: String, change: RegionCell => RegionCell) extends Region {
  override def cells: CellRange = of.cells

  override def cell(at: WorldCell): RegionCell = {
    val made = change(of.cell(at))
    require(made.square == at, s"cell $at was changed into cell ${made.square}: a cell stays in its place")

    made
  }

  override def overview(of: WorldCell): RegionOverview | Null = this.of.overview(of)

  override def heights: RegionHeights = of.heights

  override def middle: GeoPoint | Null = of.middle

  override def attribution: String = of.attribution
}
