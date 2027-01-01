package me.kright.prostor.region

import me.kright.gametools.mathutil.FastRange

/** Some rows and columns of a grid. */
final case class GridPart(firstRow: Int, firstColumn: Int, rows: Int, columns: Int) derives CanEqual {
  /** the first one after it */
  def endRow: Int = firstRow + rows

  def endColumn: Int = firstColumn + columns

  /** row by row */
  inline def foreach(inline work: (Int, Int) => Unit): Unit =
    for (row <- FastRange(firstRow, endRow); column <- FastRange(firstColumn, endColumn)) work(row, column)

  def contains(row: Int, column: Int): Boolean = row >= firstRow && row < endRow && column >= firstColumn && column < endColumn

  /** by so many on each side, and no farther than another one goes */
  def wider(by: Int, within: GridPart): GridPart = {
    val (row, column) = (Math.max(firstRow - by, within.firstRow), Math.max(firstColumn - by, within.firstColumn))
    GridPart(row, column, Math.min(endRow + by, within.endRow) - row, Math.min(endColumn + by, within.endColumn) - column)
  }
}
