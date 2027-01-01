package me.kright.prostor.region

import me.kright.prostor.model.{CellRange, WorldCell}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Houses of a program in the cells of a region that has others. */
private[region] final class OwnBuildings(cells: CellRange, buildings: ArraySeq[Building], within: GroundShape | Null) {
  BuildingChecks.check(buildings)
  if (within != null) within.requireSimple("the district of new houses")
  for (house <- buildings) require(cells.contains(RegionCell.at(house.foot)), s"${BuildingChecks.nameOf(house)} stands outside of the region, which goes from ${cells.west}, ${cells.north} to ${cells.east}, ${cells.south}")

  private val places = new HousesInPlace(buildings)
  private val byCell = buildings.groupBy(house => RegionCell.at(house.foot))
  private val footprints: collection.Map[WorldCell, ArrayBuffer[GroundShape]] = {
    val found = mutable.HashMap.empty[WorldCell, ArrayBuffer[GroundShape]]
    for (shape <- OwnBuildings.footprintsOf(buildings)) new RegionCuts(cells).near(shape, RegionCell.margin)(cell => found.getOrElseUpdate(cell, ArrayBuffer.empty) += shape)
    found
  }

  val hash: String = PlainData.hash(PlainData.text(buildings)() + (if (within == null) "" else PlainData.text(within)())).take(12)

  def change(cell: RegionCell): RegionCell = {
    val gone = cell.buildings.groupBy(_.whole).iterator.filter((_, parts) => parts.exists(part => isGone(part.foot, part.shape))).map(_(0)).toSet
    cell.copy(
      buildings = cell.buildings.filterNot(house => gone.contains(house.whole)) ++ byCell.getOrElse(cell.square, ArraySeq.empty[Building]),
      footprints = cell.footprints.filterNot(shape => isGone(shape.middle, shape)) ++ footprints.getOrElse(cell.square, ArrayBuffer.empty[GroundShape]),
      spots = cell.spots.filterNot(spot => places.contains(spot.place)))
  }

  private def isGone(foot: GroundPoint, shape: GroundShape): Boolean = within != null && within.contains(foot.x, foot.z) || places.inPlaceOf(shape).nonEmpty
}


private[region] object OwnBuildings {
  /** of whole houses, without what is open below */
  def footprintsOf(buildings: ArraySeq[Building]): ArraySeq[GroundShape] =
    buildings.filter(_.kind != BuildingKind.Canopy).groupBy(_.whole).toVector.sortBy(_(0)).to(ArraySeq).flatMap((_, parts) => GroundShape.of(Jts.union(parts.map(_.shape.toJts))))
}
