package me.kright.prostor.model

/** A square of the ground, one of a grid whose lines go through x = 0 and z = 0: what is made, kept and shown at once. Cell 0, 0 lies to the south and the east of the middle.
 *
 * @param ix   the column, to the east
 * @param iz   the row, to the south
 * @param side metres */
final case class WorldCell(ix: Int, iz: Int, side: Double) derives CanEqual {
  require(side > 0, s"a cell of $side m")

  def west: Double = ix * side

  def east: Double = (ix + 1) * side

  def north: Double = iz * side

  def south: Double = (iz + 1) * side

  def middleX: Double = west + side / 2

  def middleZ: Double = north + side / 2

  /** The cells of a finer grid that make it up, row by row.
   *
   * @param finer their side, metres: this one's is some times as long */
  def cells(finer: Double): Iterator[WorldCell] = {
    val times = Math.round(side / finer).toInt
    Iterator.tabulate(times * times)(i => WorldCell(ix * times + i % times, iz * times + i / times, finer))
  }

  /** each place is in one cell of a grid, that on a line in the one to the south or the east of it */
  def contains(x: Double, z: Double): Boolean = WorldCell.at(x, z, side) == this
}


object WorldCell {
  def at(x: Double, z: Double, side: Double): WorldCell = WorldCell(Math.floor(x / side).toInt, Math.floor(z / side).toInt, side)
}
