package me.kright.prostor.loading

import me.kright.prostor.model.{CellRange, WorldCell}

import scala.collection.immutable.ArraySeq

/** The squares of one form that a world has, and how they are made together.
 *
 * @param cells of the finest form */
private[loading] final class CellGrid(cells: CellRange, val side: Double, val together: Int) {
  /** squares of this side that `cells` touch */
  val range: CellRange = {
    val times = Math.round(side / cells.side).toInt
    CellRange(Math.floorDiv(cells.firstX, times), Math.floorDiv(cells.firstZ, times), Math.floorDiv(cells.lastX, times), Math.floorDiv(cells.lastZ, times), side)
  }
  /** those that are made at once are one cell of it */
  val groups: CellRange =
    CellRange(Math.floorDiv(range.firstX, together), Math.floorDiv(range.firstZ, together), Math.floorDiv(range.lastX, together), Math.floorDiv(range.lastZ, together), side * together)

  /** of this grid, by rows, in each from the west */
  def within(coarser: WorldCell): ArraySeq[WorldCell] = {
    val times = Math.round(coarser.side / side).toInt
    ArraySeq.from(for {
      iz <- Math.max(range.firstZ, coarser.iz * times) to Math.min(range.lastZ, coarser.iz * times + times - 1)
      ix <- Math.max(range.firstX, coarser.ix * times) to Math.min(range.lastX, coarser.ix * times + times - 1)
    } yield WorldCell(ix, iz, side))
  }

  def groupOf(cell: WorldCell): WorldCell = WorldCell(Math.floorDiv(cell.ix, together), Math.floorDiv(cell.iz, together), groups.side)
}


private[loading] object CellGrid {
  def keyOf(cell: WorldCell): Long = keyOf(cell.ix, cell.iz)

  def keyOf(ix: Int, iz: Int): Long = ix.toLong << 32 | iz & 0xffffffffL
}
