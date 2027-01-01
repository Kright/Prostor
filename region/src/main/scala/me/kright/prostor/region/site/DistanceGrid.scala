package me.kright.prostor.region.site

import me.kright.prostor.region.{GroundPoint, GroundShape, PointGrid}


/** How far the nearest thing of one kind is, in squares: marked, then [[spread]], then asked. Up to 80 squares, 6 % off at most, and never more than a square too far.
 *
 * @param side squares along each side
 * @param step metres along a side of a square */
final class DistanceGrid(val west: Double, val north: Double, val side: Int, val step: Double) {
  /** thirds of a square, without a sign; null while nothing is marked */
  private var steps: PointGrid | Null = null
  /** a wider square is marked by its middle, or all would grow by it */
  private val beyond = Math.min(step, 0.5) * 0.71

  private def marked: PointGrid = {
    val known = steps
    if (known != null) known else {
      val made = new PointGrid(west + step / 2, north + step / 2, step, side, side)
      java.util.Arrays.fill(made.values, 255.toByte)
      steps = made
      made
    }
  }

  def fill(shape: GroundShape): Unit = {
    val net = marked
    net.fill(shape, 0)
    // squares that the border alone goes through
    for (ring <- shape.rings; i <- 0 until ring.size) border(net.values, ring(i), ring(if (i + 1 == ring.size) 0 else i + 1))
  }

  /** @param square row * side + column */
  def mark(square: Int): Unit = marked.values(square) = 0

  private def border(steps: Array[Byte], from: GroundPoint, to: GroundPoint): Unit = {
    val count = Math.ceil(2 * (to - from).length / step).toInt
    var i = 0
    while (i < count) {
      val (column, row) = (at(from.x + (to.x - from.x) * i / count - west), at(from.z + (to.z - from.z) * i / count - north))
      if (column >= 0 && row >= 0 && column < side && row < side) steps(row * side + column) = 0
      i += 1
    }
  }

  /** all squares that have a point within `reach` metres of it */
  def line(from: GroundPoint, to: GroundPoint, reach: Double): Unit = {
    val steps = marked.values
    val wide = reach + beyond
    val (firstRow, lastRow) = (at(Math.min(from.z, to.z) - wide - north), at(Math.max(from.z, to.z) + wide - north))
    val (firstColumn, lastColumn) = (at(Math.min(from.x, to.x) - wide - west), at(Math.max(from.x, to.x) + wide - west))
    val (wayX, wayZ) = (to.x - from.x, to.z - from.z)
    val square = Math.max(wayX * wayX + wayZ * wayZ, 1e-9)
    var row = Math.max(firstRow, 0)
    while (row <= Math.min(lastRow, side - 1)) {
      val z = north + (row + 0.5) * step - from.z
      var column = Math.max(firstColumn, 0)
      while (column <= Math.min(lastColumn, side - 1)) {
        val x = west + (column + 0.5) * step - from.x
        val along = Math.clamp((x * wayX + z * wayZ) / square, 0.0, 1.0)
        val (offX, offZ) = (x - along * wayX, z - along * wayZ)
        if (offX * offX + offZ * offZ <= wide * wide) steps(row * side + column) = 0
        column += 1
      }
      row += 1
    }
  }

  /** to be called once, after all is marked: from here on the squares know how far it is */
  def spread(): this.type = {
    if (steps != null) spread(steps.nn.values)
    this
  }

  private def spread(steps: Array[Byte]): Unit = {
    val end = side * side
    pass(steps, first = side + 1, last = end - 1, by = 1)
    pass(steps, first = end - side - 2, last = 0, by = -1)
  }

  /** each square learns from the one before it and from three of the row before */
  private inline def pass(steps: Array[Byte], first: Int, last: Int, inline by: Int): Unit = {
    var i = first
    var before = steps(i - by) & 255
    var (corner, beside, next) = (steps(i - by * (side + 1)) & 255, steps(i - by * side) & 255, 0)
    while (i != last) {
      next = steps(i - by * (side - 1)) & 255
      val here = steps(i) & 255
      if (here == 0) before = 0
      else {
        before = Math.min(here, Math.min(Math.min(before, beside) + 3, Math.min(corner, next) + 4))
        steps(i) = before.toByte
      }
      corner = beside
      beside = next
      i += by
    }
  }

  /** metres; 0 where it is, and beyond the grid */
  def metres(place: GroundPoint): Double = {
    val (column, row) = (at(place.x - west), at(place.z - north))
    val known = steps
    if (column < 0 || row < 0 || column >= side || row >= side) 0 else (if (known == null) 255 else known(column, row) & 255) * step / 3
  }

  private inline def at(metres: Double): Int = Math.floor(metres / step).toInt
}
