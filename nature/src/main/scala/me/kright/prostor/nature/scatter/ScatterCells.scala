package me.kright.prostor.nature.scatter

/** A square grid with one place in each cell, and numbers of 0 to 1 for what stands there: all by the seed and the cell alone, for any thread, without garbage.
 *
 * @param spacing of the grid, metres; two places are a third of it from each other at least */
private[nature] final class ScatterCells(val spacing: Double, seed: Int) {
  def x(column: Int, row: Int): Double = (column + 0.17 + 0.66 * share(column, row, 0)) * spacing

  def z(column: Int, row: Int): Double = (row + 0.17 + 0.66 * share(column, row, 1)) * spacing

  def scale(column: Int, row: Int): Double = Thinning.least + (Thinning.most - Thinning.least) * share(column, row, 2)

  def yaw(column: Int, row: Int): Double = 2 * Math.PI * share(column, row, 3)

  /** whether it is there: below the chance of the place */
  def luck(column: Int, row: Int): Double = share(column, row, 4)

  /** which one of several */
  def choice(column: Int, row: Int): Double = share(column, row, 5)

  /** the cell of a place on one axis */
  def of(metres: Double): Int = Math.floor(metres / spacing).toInt

  private def share(column: Int, row: Int, which: Int): Double = {
    // SplitMix64
    var h = seed * 0x632BE59BD9B4E019L + column * 0x9E3779B97F4A7C15L + row * 0xD1B54A32D192ED03L + which * 0x8CB92BA72F3D8DD7L
    h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L
    h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL
    ((h ^ (h >>> 31)) >>> 11) / (1L << 53).toDouble
  }
}
