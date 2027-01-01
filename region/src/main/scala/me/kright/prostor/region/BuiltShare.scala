package me.kright.prostor.region

import me.kright.gametools.mathutil.FastRange

/** How much of the ground within some 30 m of a place is under houses: 0 in a field, 0.2 in a suburb, 0.6 in an old town. The same in all cells that know the place. */
final class BuiltShare(cell: RegionCell) {
  import BuiltShare.*

  private val (west, north) = (cell.square.west - margin, cell.square.north - margin)
  private val shares: Array[Double] = marked().mean(reach).mean(reach).values

  def at(x: Double, z: Double): Double = {
    val (u, v) = (Math.clamp((x - west) / step - 0.5, 0.0, side - 1.001), Math.clamp((z - north) / step - 0.5, 0.0, side - 1.001))
    val (column, row) = (u.toInt, v.toInt)
    val (right, down) = (u - column, v - row)
    val i = row * side + column
    (shares(i) * (1 - right) + shares(i + 1) * right) * (1 - down) + (shares(i + side) * (1 - right) + shares(i + side + 1) * right) * down
  }

  private def marked(): HeightGrid = {
    val marks = new HeightGrid(GridPart(0, 0, side, side))
    for (house <- cell.footprints) {
      val box = Jts.box(house.outline)
      for (row <- FastRange(index(box.getMinY - north), index(box.getMaxY - north) + 1); column <- FastRange(index(box.getMinX - west), index(box.getMaxX - west) + 1))
        if (house.contains(west + (column + 0.5) * step, north + (row + 0.5) * step)) marks(row, column) = 1
    }
    marks
  }

  private def index(metres: Double): Int = Math.clamp((metres / step).toLong, 0, side - 1)
}


private object BuiltShare {
  /** metres of a mark, and how many to each side make a mean, twice */
  inline val step = 4.0
  inline val reach = 3
  val margin: Double = RegionCell.margin
  val side: Int = ((RegionCell.side + 2 * margin) / step).toInt
}
