package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.WorldCell
import org.locationtech.jts.geom.Envelope

/** The numbers of things by the squares of a cell that their boxes touch: `lists` from `starts(square)` to `starts(square + 1)`, in the order of the numbers.
 *
 * @param side of a square, metres
 * @param box  puts the box of a thing into the empty one that it gets; what leaves it empty is in no square. What goes beyond the cell is in the squares at its border */
final class SquareLists(cell: WorldCell, side: Double, things: Int)(box: (Int, Envelope) => Unit) {
  /** squares along a side */
  val count: Int = Math.ceil(cell.side / side).toInt
  val (starts, lists) = {
    val sizes = new Array[Int](count * count + 1)
    val around = new Envelope()
    def each(use: (Int, Int) => Unit): Unit =
      for (thing <- FastRange(things)) {
        around.setToNull()
        box(thing, around)
        if (!around.isNull) for (row <- FastRange(this.row(around.getMinY), this.row(around.getMaxY) + 1); column <- FastRange(this.column(around.getMinX), this.column(around.getMaxX) + 1)) use(row * count + column, thing)
      }
    each((square, _) => sizes(square + 1) += 1)
    for (i <- FastRange(count * count)) sizes(i + 1) += sizes(i)
    val (all, next) = (new Array[Int](sizes(count * count)), sizes.clone)
    each { (square, thing) =>
      all(next(square)) = thing
      next(square) += 1
    }
    (sizes, all)
  }

  def column(x: Double): Int = Math.clamp(((x - cell.west) / side).toLong, 0, count - 1)

  def row(z: Double): Int = Math.clamp(((z - cell.north) / side).toLong, 0, count - 1)

  def squareAt(x: Double, z: Double): Int = row(z) * count + column(x)
}
