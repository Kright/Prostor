package me.kright.prostor.region.surface

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dEdge
import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.{RegionSolid, RegionWall}

import scala.collection.mutable

/** What stops who goes through a cell: upright faces and round things, found by squares. */
private[region] final class CellWalls(cell: WorldCell, val walls: FlatArray[RegionWall], val solids: FlatArray[RegionSolid]) {
  import CellWalls.*

  val squaresOfWalls: SquareLists = new SquareLists(cell, CellFloors.side, walls.size)({ (i, box) =>
    val wall = walls(i)
    box.expandToInclude(wall.from.x, wall.from.z)
    box.expandToInclude(wall.to.x, wall.to.z)
    // that of the neighbour has those beyond
    if (box.getMaxX < cell.west || box.getMinX > cell.east || box.getMaxY < cell.north || box.getMinY > cell.south) box.setToNull()
  })
  val squaresOfSolids: SquareLists = new SquareLists(cell, CellFloors.side, solids.size)({ (i, box) =>
    val solid = solids(i)
    box.expandToInclude(solid.foot.x, solid.foot.z)
    box.expandBy(solid.radius)
  })

  /** Puts who is in the way of something out of it, by one step for each thing. One whom nothing stops from its front, but who has come behind a face, goes back through the nearest.
   *
   * @return whether it has moved */
  def push(who: PushedPlace): Boolean = {
    val (startX, startZ) = (who.x, who.z)
    var (nearest, back) = (-1, -broughtBack)
    val (firstRow, lastRow) = (squaresOfWalls.row(who.z - who.radius), squaresOfWalls.row(who.z + who.radius))
    val (firstColumn, lastColumn) = (squaresOfWalls.column(who.x - who.radius), squaresOfWalls.column(who.x + who.radius))
    var row = firstRow
    while (row <= lastRow) {
      var column = firstColumn
      while (column <= lastColumn) {
        val square = row * squaresOfWalls.count + column
        var i = squaresOfWalls.starts(square)
        while (i < squaresOfWalls.starts(square + 1)) {
          val wall = squaresOfWalls.lists(i)
          val behind = pushFrom(wall, who)
          if (behind > back) {
            back = behind
            nearest = wall
          }
          i += 1
        }
        i = squaresOfSolids.starts(square)
        while (i < squaresOfSolids.starts(square + 1)) {
          pushFromSolid(squaresOfSolids.lists(i), who)
          i += 1
        }
        column += 1
      }
      row += 1
    }
    if (nearest >= 0 && who.x == startX && who.z == startZ) pushBack(nearest, who)
    who.x != startX || who.z != startZ
  }

  /** those that are not farther than that */
  def near(x: Double, z: Double, radius: Double, to: mutable.Set[RegionWall]): Unit =
    for (row <- FastRange(squaresOfWalls.row(z - radius), squaresOfWalls.row(z + radius) + 1); column <- FastRange(squaresOfWalls.column(x - radius), squaresOfWalls.column(x + radius) + 1);
         i <- FastRange(squaresOfWalls.starts(row * squaresOfWalls.count + column), squaresOfWalls.starts(row * squaresOfWalls.count + column + 1))) {
      val wall = walls(squaresOfWalls.lists(i))
      val level = Pga3dPoint(x, wall.from.y, z)
      if ((Pga3dEdge(wall.from, wall.to.copy(y = wall.from.y)).getNearestPoint(level) - level).norm <= radius) to += wall
    }

  /** @return metres from the face, less than 0, for who is behind it; minus infinity for who is not */
  private def pushFrom(number: Int, who: PushedPlace): Double = {
    val wall = 7 * number
    val numbers = walls.array
    val (fromX, fromY, fromZ) = (numbers(wall), numbers(wall + 1), numbers(wall + 2))
    val (wayX, wayY, wayZ) = (numbers(wall + 3) - fromX, numbers(wall + 4) - fromY, numbers(wall + 5) - fromZ)
    val (outX, outZ) = (who.x - fromX, who.z - fromZ)
    val square = wayX * wayX + wayZ * wayZ
    val along = (outX * wayX + outZ * wayZ) / square
    val share = Math.clamp(along, 0.0, 1.0)
    val foot = fromY + wayY * share
    if (who.y + PushedPlace.under < foot || who.y > foot + numbers(wall + 6)) return Double.NegativeInfinity
    val before = (outZ * wayX - outX * wayZ) / Math.sqrt(square)
    if (before < 0 && share == along) return before
    val (byX, byZ) = (outX - wayX * share, outZ - wayZ * share)
    who.away(byX, byZ, Math.sqrt(byX * byX + byZ * byZ), who.radius)
    Double.NegativeInfinity
  }

  private def pushBack(number: Int, who: PushedPlace): Unit = {
    val wall = 7 * number
    val numbers = walls.array
    val (wayX, wayZ) = (numbers(wall + 3) - numbers(wall), numbers(wall + 5) - numbers(wall + 2))
    val length = Math.sqrt(wayX * wayX + wayZ * wayZ)
    val before = ((who.z - numbers(wall + 2)) * wayX - (who.x - numbers(wall)) * wayZ) / length
    who.x -= wayZ / length * (who.radius - before)
    who.z += wayX / length * (who.radius - before)
  }

  private def pushFromSolid(number: Int, who: PushedPlace): Unit = {
    val solid = 5 * number
    val numbers = solids.array
    val foot = numbers(solid + 1)
    if (who.y + PushedPlace.under >= foot && who.y <= foot + numbers(solid + 4)) {
      val (byX, byZ) = (who.x - numbers(solid), who.z - numbers(solid + 2))
      who.away(byX, byZ, Math.sqrt(byX * byX + byZ * byZ), who.radius + numbers(solid + 3))
    }
  }

  /** metres along a unit vector to the first wall or thing of a square; infinity if none is nearer than `within` */
  def hit(square: Int, fromX: Double, fromY: Double, fromZ: Double, wayX: Double, wayY: Double, wayZ: Double, within: Double): Double = {
    var least = within
    var i = squaresOfWalls.starts(square)
    while (i < squaresOfWalls.starts(square + 1)) {
      val wall = 7 * squaresOfWalls.lists(i)
      val numbers = walls.array
      val (outX, outZ) = (numbers(wall) - fromX, numbers(wall + 2) - fromZ)
      val (alongX, alongY, alongZ) = (numbers(wall + 3) - numbers(wall), numbers(wall + 4) - numbers(wall + 1), numbers(wall + 5) - numbers(wall + 2))
      val across = wayX * alongZ - wayZ * alongX
      val far = (outX * alongZ - outZ * alongX) / across
      val share = (outX * wayZ - outZ * wayX) / across
      if (far >= 0 && far < least && share >= 0 && share <= 1) {
        val over = fromY + wayY * far - numbers(wall + 1) - alongY * share
        if (over >= 0 && over <= numbers(wall + 6)) least = far
      }
      i += 1
    }
    i = squaresOfSolids.starts(square)
    while (i < squaresOfSolids.starts(square + 1)) {
      val solid = 5 * squaresOfSolids.lists(i)
      val numbers = solids.array
      val (outX, outZ, radius) = (numbers(solid) - fromX, numbers(solid + 2) - fromZ, numbers(solid + 3))
      val level = wayX * wayX + wayZ * wayZ
      val nearest = outX * wayX + outZ * wayZ
      val rest = nearest * nearest - level * (outX * outX + outZ * outZ - radius * radius)
      if (rest > 0 && level > 0) {
        val far = (nearest - Math.sqrt(rest)) / level
        val over = fromY + wayY * far - numbers(solid + 1)
        if (far >= 0 && far < least && over >= 0 && over <= numbers(solid + 4)) least = far
      }
      i += 1
    }
    if (least < within) least else Double.PositiveInfinity
  }
}


private[region] object CellWalls {
  /** metres behind a face from which one is brought back */
  private inline val broughtBack = 0.6
}
