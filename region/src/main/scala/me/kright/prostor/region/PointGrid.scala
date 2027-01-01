package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange

/** A number at each point of a level net, painted by shapes: what is painted later lies on what was there.
 *
 * @param x    of the first column, z of the first row, metres
 * @param step from point to point */
final class PointGrid(val x: Double, val z: Double, val step: Double, val columns: Int, val rows: Int) {
  /** by rows */
  val values: Array[Byte] = new Array(columns * rows)
  private var crossings = new Array[Double](64)
  private val starts = new Array[Int](rows + 1)
  private val ends = new Array[Int](rows)

  def apply(column: Int, row: Int): Byte = values(row * columns + column)

  /** An edge is looked at once, and not in each row: a coast has thousands of them. */
  def fill(shape: GroundShape, value: Byte): Unit = {
    val rings = shape.rings
    val box = Jts.box(shape.outline)
    shape.holes.foreach(hole => box.expandToInclude(Jts.box(hole)))
    val firstRow = Math.clamp(Math.ceil((box.getMinY - z) / step).toLong, 0, rows)
    val endRow = Math.clamp(Math.ceil((box.getMaxY - z) / step).toLong, firstRow, rows)
    // where the crossings of a row begin
    java.util.Arrays.fill(starts, firstRow, endRow + 1, 0)
    for (ring <- rings) cross(ring)((row, _) => starts(row + 1) += 1)
    for (row <- FastRange(firstRow, endRow)) starts(row + 1) += starts(row)
    if (crossings.length < starts(endRow)) crossings = new Array(2 * starts(endRow))
    System.arraycopy(starts, firstRow, ends, firstRow, endRow - firstRow)
    for (ring <- rings) cross(ring) { (row, at) =>
      crossings(ends(row)) = at
      ends(row) += 1
    }
    for (row <- FastRange(firstRow, endRow)) {
      java.util.Arrays.sort(crossings, starts(row), ends(row))
      for (i <- FastRange((ends(row) - starts(row)) / 2)) {
        val from = Math.max(0, Math.ceil((crossings(starts(row) + 2 * i) - x) / step).toInt)
        val to = Math.min(columns - 1, Math.floor((crossings(starts(row) + 2 * i + 1) - x) / step).toInt)
        if (from <= to) java.util.Arrays.fill(values, row * columns + from, row * columns + to + 1, value)
      }
    }
  }

  /** a band of a width, of one point at least */
  def draw(line: GroundLine, width: Double, value: Byte): Unit = {
    val reach = Math.max(width, step) / 2
    for (i <- FastRange(line.points.size - 1)) {
      val (from, to) = (line.points(i), line.points(i + 1))
      val way = to - from
      val square = Math.max(way.x * way.x + way.z * way.z, 1e-9)
      val firstRow = Math.max(0, Math.ceil((Math.min(from.z, to.z) - reach - z) / step).toInt)
      val lastRow = Math.min(rows - 1, Math.floor((Math.max(from.z, to.z) + reach - z) / step).toInt)
      for (row <- FastRange(firstRow, lastRow + 1)) {
        // only the piece of the line that comes near this row
        val atZ = z + row * step
        val (low, high) = if (Math.abs(way.z) < 1e-9) (0.0, 1.0) else {
          val (a, b) = ((atZ - reach - from.z) / way.z, (atZ + reach - from.z) / way.z)
          (Math.clamp(Math.min(a, b), 0.0, 1.0), Math.clamp(Math.max(a, b), 0.0, 1.0))
        }
        val (a, b) = (from.x + way.x * low, from.x + way.x * high)
        val firstColumn = Math.max(0, Math.ceil((Math.min(a, b) - reach - x) / step).toInt)
        val lastColumn = Math.min(columns - 1, Math.floor((Math.max(a, b) + reach - x) / step).toInt)
        for (column <- FastRange(firstColumn, lastColumn + 1)) {
          val (dx, dz) = (x + column * step - from.x, atZ - from.z)
          val share = Math.clamp((dx * way.x + dz * way.z) / square, 0.0, 1.0)
          if (Math.hypot(dx - way.x * share, dz - way.z * share) <= reach) values(row * columns + column) = value
        }
      }
    }
  }

  /** tells for each edge of a ring the rows that it crosses, and where */
  private inline def cross(ring: FlatArray[GroundPoint])(inline told: (Int, Double) => Unit): Unit = {
    var last = ring(ring.size - 1)
    for (i <- FastRange(ring.size)) {
      val point = ring(i)
      val (low, high) = (Math.min(last.z, point.z), Math.max(last.z, point.z))
      if (high >= z && low < z + rows * step) for (row <- FastRange(Math.max(0, Math.ceil((low - z) / step).toInt), Math.min(rows, Math.ceil((high - z) / step).toInt)))
        told(row, last.x + (z + row * step - last.z) / (point.z - last.z) * (point.x - last.x))
      last = point
    }
  }
}
