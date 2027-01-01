package me.kright.prostor.region

import scala.collection.immutable.ArraySeq

/** Short words for small regions out of lists. */
object ListedCells {
  def line(points: (Double, Double)*): GroundLine = GroundLine.of(points.map((x, z) => GroundPoint(x, z))*)

  /** of a level region, the cell from 0, 0 to 500, 500 */
  def cell(streets: ArraySeq[Street] = ArraySeq.empty, buildings: ArraySeq[Building] = ArraySeq.empty, areas: ArraySeq[RegionArea] = ArraySeq.empty, waters: ArraySeq[RegionWater] = ArraySeq.empty,
           rails: ArraySeq[Rail] = ArraySeq.empty, spots: ArraySeq[RegionSpot] = ArraySeq.empty): RegionCell =
    Region.of("cell", streets, buildings, areas, waters, rails = rails, spots = spots).cell(RegionCell.at(GroundPoint(0, 0)))
}
