package me.kright.prostor.region.surface

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer}
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.*

/** Lays flat things on a surface of triangles: each is cut along their edges, so it lies on them to the hair, and ends where the surface is of another kind.
 *
 * @param isUnder whether a piece of the ground gets it */
final class Drape(ground: GroundPlan, surface: CellGround, isUnder: RegionGroundKind => Boolean) {
  private val pieces = ground.pieces
  private val squares = new SquareLists(ground.cell.square, Drape.side, pieces.triangles)((triangle, box) =>
    if (isUnder(ground.uses(pieces.regions(triangle)))) for (corner <- FastRange(3 * triangle, 3 * triangle + 3)) {
      val at = pieces.points(pieces.corners(corner))
      box.expandToInclude(at.x, at.z)
    })

  private var polygon, cut = FlatBuffer[GroundPoint]()

  /** @param mark counterclockwise as seen from above
   * @param over metres over the surface */
  def lay(mark: RoadMark, sheet: Sheet, u: Double, v: Double, color: LinearColor, over: Double = 0.004): Unit = {
    val corners = Array(mark.a, mark.b, mark.c, mark.d)
    val (left, right) = (corners.iterator.map(_.x).min, corners.iterator.map(_.x).max)
    val (up, down) = (corners.iterator.map(_.z).min, corners.iterator.map(_.z).max)
    val cell = ground.cell.square
    if (right <= cell.west || left >= cell.east || down <= cell.north || up >= cell.south) return
    val isCounterclockwise = GroundShape.signedArea(FlatArray(corners*)) > 0
    val (firstRow, lastRow, firstColumn, lastColumn) = (squares.row(up), squares.row(down), squares.column(left), squares.column(right))
    for (row <- FastRange(firstRow, lastRow + 1); column <- FastRange(firstColumn, lastColumn + 1); i <- FastRange(squares.starts(row * squares.count + column), squares.starts(row * squares.count + column + 1))) {
      val triangle = squares.lists(i)
      val (a, b, c) = (pieces.points(pieces.corners(3 * triangle)), pieces.points(pieces.corners(3 * triangle + 1)), pieces.points(pieces.corners(3 * triangle + 2)))
      // a triangle in several squares belongs to the first of them that the mark meets
      val isHere = row == Math.max(firstRow, squares.row(Math.min(a.z, Math.min(b.z, c.z)))) && column == Math.max(firstColumn, squares.column(Math.min(a.x, Math.min(b.x, c.x))))
      if (isHere) {
        polygon.clear()
        for (k <- FastRange(4)) polygon += corners(if (isCounterclockwise) k else 3 - k)
        clip(a, b)
        clip(b, c)
        clip(c, a)
        if (polygon.size >= 3) add(triangle, a, b, c, sheet, u, v, color, over)
      }
    }
  }

  /** leaves what is to the left of a line on the map */
  private def clip(from: GroundPoint, to: GroundPoint): Unit = if (polygon.size > 0) {
    val way = to - from
    def out(point: GroundPoint): Double = (point.z - from.z) * way.x - (point.x - from.x) * way.z
    cut.clear()
    var before = polygon(polygon.size - 1)
    var outBefore = out(before)
    for (i <- FastRange(polygon.size)) {
      val point = polygon(i)
      val here = out(point)
      if (here > 0 != outBefore > 0) cut += before + (point - before) * (outBefore / (outBefore - here))
      if (here <= 0) cut += point
      before = point
      outBefore = here
    }
    val old = polygon
    polygon = cut
    cut = old
  }

  private def add(triangle: Int, a: GroundPoint, b: GroundPoint, c: GroundPoint, sheet: Sheet, u: Double, v: Double, color: LinearColor, over: Double): Unit = {
    val corner = 3 * triangle
    val (y, yB, yC) = (surface.heightOf(pieces.corners(corner), corner), surface.heightOf(pieces.corners(corner + 1), corner), surface.heightOf(pieces.corners(corner + 2), corner))
    val area = (b.x - a.x) * (c.z - a.z) - (c.x - a.x) * (b.z - a.z)
    if (Math.abs(area) < 1e-7) return
    var first = 0
    for (i <- FastRange(polygon.size)) {
      val at = polygon(i)
      val ofB = ((at.x - a.x) * (c.z - a.z) - (c.x - a.x) * (at.z - a.z)) / area
      val ofC = ((b.x - a.x) * (at.z - a.z) - (at.x - a.x) * (b.z - a.z)) / area
      val vertex = sheet.vertex(at.x, y + (yB - y) * ofB + (yC - y) * ofC + over, at.z, CellGround.up, u, v, color)
      if (i == 0) first = vertex else if (i > 1) sheet.triangle(first, vertex - 1, vertex)
    }
  }
}


private object Drape {
  private val side = 12.5
}
