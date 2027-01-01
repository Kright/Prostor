package me.kright.prostor.scenery.around

import me.kright.gametools.mathutil.FastRange

/** How many of the points around each one are such, at one price however far around. */
final class PointShares(val columns: Int, val rows: Int)(isCounted: (Int, Int) => Boolean) {
  /** of the points to the north and the west of a corner */
  private val before: Array[Int] = {
    val sums = new Array[Int]((columns + 1) * (rows + 1))
    for (row <- FastRange(rows)) {
      var ofRow = 0
      for (column <- FastRange(columns)) {
        if (isCounted(column, row)) ofRow += 1
        sums((row + 1) * (columns + 1) + column + 1) = sums(row * (columns + 1) + column + 1) + ofRow
      }
    }
    sums
  }

  /** of those up to `reach` points away */
  def count(column: Int, row: Int, reach: Int): Int = {
    val (west, east) = (Math.max(0, column - reach), Math.min(columns, column + reach + 1))
    val (north, south) = (Math.max(0, row - reach), Math.min(rows, row + reach + 1))
    def to(column: Int, row: Int): Int = before(row * (columns + 1) + column)
    to(east, south) - to(west, south) - to(east, north) + to(west, north)
  }

  def share(column: Int, row: Int, reach: Int): Double = {
    val across = Math.min(columns, column + reach + 1) - Math.max(0, column - reach)
    count(column, row, reach).toDouble / (across * (Math.min(rows, row + reach + 1) - Math.max(0, row - reach)))
  }
}
