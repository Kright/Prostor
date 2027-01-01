package me.kright.prostor.region

import me.kright.gametools.mathutil.FastRange

/** Numbers by the row along +z, then by the column along +x: a window of a larger grid, whose rows and columns count here too. Beyond the window there is nothing: a mean at its edge is of fewer numbers. */
private[region] final class HeightGrid(val part: GridPart) {
  val values: Array[Double] = new Array(part.rows * part.columns)

  inline def apply(row: Int, column: Int): Double = values((row - part.firstRow) * part.columns + column - part.firstColumn)

  inline def update(row: Int, column: Int, value: Double): Unit = values((row - part.firstRow) * part.columns + column - part.firstColumn) = value

  inline def fill(inline value: (Int, Int) => Double): HeightGrid = {
    part.foreach((row, column) => this(row, column) = value(row, column))
    this
  }

  /** of a square of `2 * reach + 1` points around each */
  def least(reach: Int): HeightGrid = both(reach, (one, other) => Math.min(one, other), (all, _) => all)

  def most(reach: Int): HeightGrid = both(reach, (one, other) => Math.max(one, other), (all, _) => all)

  def mean(reach: Int): HeightGrid = both(reach, _ + _, _ / _)

  /** along rows, then along columns: a square for all three */
  private inline def both(reach: Int, inline of: (Double, Double) => Double, inline end: (Double, Int) => Double): HeightGrid = {
    val (along, result) = (new HeightGrid(part), new HeightGrid(part))
    part.foreach { (row, column) =>
      val (from, to) = (Math.max(part.firstColumn, column - reach), Math.min(part.endColumn, column + reach + 1))
      var all = this(row, from)
      for (i <- FastRange(from + 1, to)) all = of(all, this(row, i))
      along(row, column) = end(all, to - from)
    }
    part.foreach { (row, column) =>
      val (from, to) = (Math.max(part.firstRow, row - reach), Math.min(part.endRow, row + reach + 1))
      var all = along(from, column)
      for (i <- FastRange(from + 1, to)) all = of(all, along(i, column))
      result(row, column) = end(all, to - from)
    }
    result
  }
}
