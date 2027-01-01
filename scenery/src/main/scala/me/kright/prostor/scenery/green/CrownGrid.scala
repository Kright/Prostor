package me.kright.prostor.scenery.green

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.{GroundPoint, RegionCell}

import scala.collection.mutable.ArrayBuffer

/** Circles on the ground of a cell, to ask what is near. */
private final class CrownGrid(cell: WorldCell) {
  import CrownGrid.*

  private val squares = Array.fill[ArrayBuffer[(at: GroundPoint, radius: Double)] | Null](side * side)(null)

  def add(at: GroundPoint, radius: Double): Unit = {
    val i = index(at.z - cell.north) * side + index(at.x - cell.west)
    val known = squares(i)
    if (known != null) known += ((at = at, radius = radius)) else squares(i) = ArrayBuffer((at = at, radius = radius))
  }

  /** whether a circle is nearer to one of them than `share` of both radii */
  def isNear(at: GroundPoint, radius: Double, share: Double = 1): Boolean = {
    val (row, column) = (index(at.z - cell.north), index(at.x - cell.west))
    var isFound = false
    for (r <- Math.max(row - 1, 0) to Math.min(row + 1, side - 1); c <- Math.max(column - 1, 0) to Math.min(column + 1, side - 1) if !isFound) {
      val known = squares(r * side + c)
      if (known != null) isFound = known.exists(circle => (circle.at - at).length < share * (circle.radius + radius))
    }
    isFound
  }

  /** metres from a place to the edge of the nearest circle, below 0 within it; [[CrownGrid.far]] where none is near */
  def room(at: GroundPoint): Double = {
    val (row, column) = (index(at.z - cell.north), index(at.x - cell.west))
    var least = far
    for (r <- Math.max(row - 1, 0) to Math.min(row + 1, side - 1); c <- Math.max(column - 1, 0) to Math.min(column + 1, side - 1)) {
      val known = squares(r * side + c)
      if (known != null) for (circle <- known) least = Math.min(least, (circle.at - at).length - circle.radius)
    }
    least
  }

  private def index(metres: Double): Int = Math.clamp((metres / size).toLong, 0, side - 1)
}


private object CrownGrid {
  /** of a square, metres: as far as two of the widest crowns reach */
  private val size = 20.0
  /** farther than [[CrownGrid.room]] tells */
  val far = 10.0
  private val side = (RegionCell.side / size).toInt
}
