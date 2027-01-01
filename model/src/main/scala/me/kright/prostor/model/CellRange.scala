package me.kright.prostor.model

import scala.collection.immutable.ArraySeq

/** A rectangle of the cells of one grid, those of the last column and row among them.
 *
 * @param side of a cell, metres */
final case class CellRange(firstX: Int, firstZ: Int, lastX: Int, lastZ: Int, side: Double) derives CanEqual {
  require(firstX <= lastX && firstZ <= lastZ, s"cells from $firstX to $lastX and from $firstZ to $lastZ")
  require(side > 0, s"cells of $side m")

  def west: Double = firstX * side

  def north: Double = firstZ * side

  def east: Double = (lastX + 1) * side

  def south: Double = (lastZ + 1) * side

  def columns: Int = lastX - firstX + 1

  def rows: Int = lastZ - firstZ + 1

  /** the nearest to 0, 0 first */
  def cells: ArraySeq[WorldCell] =
    ArraySeq.from(for (iz <- firstZ to lastZ; ix <- firstX to lastX) yield WorldCell(ix, iz, side)).sortBy(cell => (Math.hypot(cell.middleX, cell.middleZ), cell.iz, cell.ix))

  /** false for a cell of another grid */
  def contains(cell: WorldCell): Boolean = cell.side == side && cell.ix >= firstX && cell.ix <= lastX && cell.iz >= firstZ && cell.iz <= lastZ

  /** a place, that on the border of the whole too */
  def contains(x: Double, z: Double): Boolean = x >= west && x <= east && z >= north && z <= south

  /** the whole of a square of any grid */
  def covers(square: WorldCell): Boolean = square.west >= west && square.east <= east && square.north >= north && square.south <= south

  /** a square of any grid by more than its border */
  def overlaps(square: WorldCell): Boolean = square.west < east && square.east > west && square.north < south && square.south > north

  /** Those that are within `reach` metres of a place along x and along z; if none is, the nearest to it. */
  def near(x: Double, z: Double, reach: Double): CellRange =
    CellRange(column(x - reach), row(z - reach), column(x + reach), row(z + reach), side)

  private def column(x: Double): Int = Math.clamp(Math.floor(x / side).toLong, firstX, lastX)

  private def row(z: Double): Int = Math.clamp(Math.floor(z / side).toLong, firstZ, lastZ)

  /** by so many cells on each side */
  def wider(by: Int): CellRange = CellRange(firstX - by, firstZ - by, lastX + by, lastZ + by, side)

  /** null if they have none in common; of one grid */
  def common(other: CellRange): CellRange | Null = {
    require(other.side == side, s"cells of $side m and of ${other.side} m")
    val (fromX, fromZ, toX, toZ) = (Math.max(firstX, other.firstX), Math.max(firstZ, other.firstZ), Math.min(lastX, other.lastX), Math.min(lastZ, other.lastZ))
    if (fromX <= toX && fromZ <= toZ) CellRange(fromX, fromZ, toX, toZ, side) else null
  }
}


object CellRange {
  given CanEqual[CellRange | Null, CellRange | Null] = CanEqual.derived

  /** all that a rectangle of the ground touches */
  def around(west: Double, north: Double, east: Double, south: Double, side: Double): CellRange = {
    val (first, last) = (WorldCell.at(west, north, side), WorldCell.at(east, south, side))
    CellRange(first.ix, first.iz, last.ix, last.iz, side)
  }
}
