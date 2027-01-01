package me.kright.prostor.osm.source

import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.region.RegionCell

import scala.collection.immutable.ArraySeq

/** A square of [[CellBlock.side]] × [[CellBlock.side]] cells of the grid around a middle: what is cut, written and reckoned at once. */
private[osm] final case class CellBlock(ix: Int, iz: Int) derives CanEqual {
  import CellBlock.side

  /** of a cell in it, from 0 to 63 */
  def numberOf(cell: WorldCell): Int = Math.floorMod(cell.iz, side) * side + Math.floorMod(cell.ix, side)

  /** those of a place in their order, by rows */
  def cells(of: CellRange): ArraySeq[WorldCell] =
    for (iz <- ArraySeq.from(Math.max(this.iz * side, of.firstZ) to Math.min(this.iz * side + side - 1, of.lastZ)); ix <- Math.max(this.ix * side, of.firstX) to Math.min(this.ix * side + side - 1, of.lastX)) yield WorldCell(ix, iz, of.side)
}


private[osm] object CellBlock {
  /** cells along a side: 4 km */
  val side = 8

  def of(cell: WorldCell): CellBlock = CellBlock(Math.floorDiv(cell.ix, side), Math.floorDiv(cell.iz, side))

  /** by rows */
  def around(cells: CellRange): ArraySeq[CellBlock] = {
    val (first, last) = (of(WorldCell(cells.firstX, cells.firstZ, cells.side)), of(WorldCell(cells.lastX, cells.lastZ, cells.side)))
    for (iz <- ArraySeq.from(first.iz to last.iz); ix <- first.ix to last.ix) yield CellBlock(ix, iz)
  }
}
