package me.kright.prostor.light.lamp

import me.kright.gametools.flatarray.FlatView
import me.kright.prostor.light.LampVolume

/** 4 × 4 × 4 cells: which of them a lamp shines into, as bits. */
private[light] object LampBlock {
  inline val size = 64

  def indexOf(x: Int, y: Int, z: Int): Int = (y * 4 + z) * 4 + x

  /** @param number of the lamp in `lamps`: passed as an argument the lamp would be an object
   *  @param fromX  where the block begins
   *  @param side   of a cell */
  def maskOf(lamps: FlatView[LampVolume], number: Int, fromX: Double, fromY: Double, fromZ: Double, side: Double): Long = {
    val lamp = lamps(number)
    val (x, y, z) = (lamp.place.x - fromX, lamp.place.y - fromY, lamp.place.z - fromZ)
    if (lamp.isAllOver(2 * side - x, 2 * side - y, 2 * side - z, half = 2 * side)) return -1

    val (endX, endY, endZ) = (end(x + lamp.reach, side), end(y + lamp.reach, side), end(z + lamp.reach, side))
    val firstX = begin(x - lamp.reach, side)
    var mask = 0L
    var row = begin(y - lamp.reach, side)
    while (row < endY) {
      val dy = apart(y, row, side)
      var line = begin(z - lamp.reach, side)
      while (line < endZ) {
        val dz = apart(z, line, side)
        val left = lamp.reach * lamp.reach - dy * dy - dz * dz
        var column = firstX
        while (column < endX) {
          val dx = apart(x, column, side)
          if (dx * dx < left && lamp.isConeMeetingCube((column + 0.5) * side - x, (row + 0.5) * side - y, (line + 0.5) * side - z, side / 2)) {
            mask |= 1L << indexOf(column, row, line)
          }
          column += 1
        }
        line += 1
      }
      row += 1
    }
    mask
  }

  // along one axis, metres from where the block begins

  def begin(metres: Double, side: Double): Int = Math.max(0, Math.floor(metres / side).toInt)

  def end(metres: Double, side: Double): Int = Math.min(4, Math.floor(metres / side).toInt + 1)

  /** from a place to a cell */
  private def apart(place: Double, index: Int, side: Double): Double = Math.max(0, Math.max(index * side - place, place - (index + 1) * side))
}
