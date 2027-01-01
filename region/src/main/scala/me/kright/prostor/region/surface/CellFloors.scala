package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.{RegionGroundKind, RegionHeights, RegionPoint}

import scala.collection.mutable

/** What carries in a cell, one triangle for each that is drawn and faces up: the ground, the stones of kerbs, bridges, and water, which carries by its bed.
 * They keep the numbers of the picture, floats from the middle of the cell. No question makes garbage. */
private[region] final class CellFloors(cell: WorldCell, heights: RegionHeights, surface: CellSurface) {
  import CellFloors.*

  /** x, y, z of each vertex */
  private val (places, corners, kinds, firstOfBridges) = {
    val (places, corners, kinds) = (mutable.ArrayBuilder.ofFloat(), mutable.ArrayBuilder.ofInt(), mutable.ArrayBuilder.ofByte())
    var count = 0
    def add(sheet: Sheet, floors: SheetFloors): Unit = {
      val numbers = Array.fill(sheet.vertices)(-1)
      for (i <- FastRange(floors.triangles.length)) {
        for (corner <- FastRange(3 * floors.triangles(i), 3 * floors.triangles(i) + 3)) {
          val vertex = sheet.corner(corner)
          if (numbers(vertex) < 0) {
            for (axis <- FastRange(3)) places += sheet.place(vertex, axis)
            numbers(vertex) = count
            count += 1
          }
          corners += numbers(vertex)
        }
        kinds += floors.kinds(i).ordinal.toByte
      }
    }
    def addAll(ground: CellGround): Unit = {
      add(ground.solid, ground.floors)
      add(ground.water, ground.waters)
    }
    addAll(surface.ground)
    val onGround = kinds.length
    surface.bridges.foreach(bridge => addAll(bridge.surface))
    (places.result(), corners.result(), kinds.result(), onGround)
  }
  val squares: SquareLists = new SquareLists(cell, side, triangles)({ (triangle, box) =>
    // floats have made some a line, which stands anyhow: the one beside it has its places
    if (area(triangle) > 1e-6) for (corner <- FastRange(3 * triangle, 3 * triangle + 3)) box.expandToInclude(x(corner) + cell.middleX, z(corner) + cell.middleZ)
  })

  def triangles: Int = kinds.length

  private def x(corner: Int): Double = places(3 * corners(corner))
  private def y(corner: Int): Double = places(3 * corners(corner) + 1)
  private def z(corner: Int): Double = places(3 * corners(corner) + 2)

  /** twice that on the map, more than 0 for one that is seen from above */
  private def area(triangle: Int): Double = {
    val (a, b, c) = (3 * triangle, 3 * triangle + 1, 3 * triangle + 2)
    (z(b) - z(a)) * (x(c) - x(a)) - (x(b) - x(a)) * (z(c) - z(a))
  }

  /** The triangle at a place that carries highest and not over `top`; where all are over it the lowest; -1 where there is none.
   *
   * It is `Pga3dTriangle` by hand: that makes a dozen objects for each question. */
  def under(x: Double, z: Double, top: Double): Int = {
    var (best, lowest) = (-1, -1)
    var (bestHeight, lowestHeight) = (Double.NegativeInfinity, Double.PositiveInfinity)
    val square = squares.squareAt(x, z)
    var i = squares.starts(square)
    val end = squares.starts(square + 1)
    while (i < end) {
      val triangle = squares.lists(i)
      if (has(triangle, x, z)) {
        val height = this.height(triangle, x, z)
        if (height <= top) {
          if (height > bestHeight) {
            best = triangle
            bestHeight = height
          }
        }
        else if (height < lowestHeight) {
          lowest = triangle
          lowestHeight = height
        }
      }
      i += 1
    }
    if (best >= 0) best else lowest
  }

  /** whether nothing that carries is lower there */
  def isUnder(x: Double, y: Double, z: Double): Boolean = {
    val lowest = under(x, z, Double.NegativeInfinity)
    lowest >= 0 && y < surface(lowest, x, z) - 1e-3
  }

  private def has(triangle: Int, atX: Double, atZ: Double): Boolean = {
    val (a, b, c) = (3 * triangle, 3 * triangle + 1, 3 * triangle + 2)
    val (outX, outZ) = (atX - cell.middleX - x(a), atZ - cell.middleZ - z(a))
    val (bx, bz, cx, cz) = (x(b) - x(a), z(b) - z(a), x(c) - x(a), z(c) - z(a))
    val area = bx * cz - cx * bz
    val ofB = (outX * cz - cx * outZ) / area
    val ofC = (bx * outZ - outX * bz) / area
    ofB >= -hair && ofC >= -hair && ofB + ofC <= 1 + hair
  }

  /** of what is drawn, for water of its surface; also beside the triangle, in its plane */
  def surface(triangle: Int, atX: Double, atZ: Double): Double = {
    val (a, b, c) = (3 * triangle, 3 * triangle + 1, 3 * triangle + 2)
    val (outX, outZ) = (atX - cell.middleX - x(a), atZ - cell.middleZ - z(a))
    val (bx, bz, cx, cz) = (x(b) - x(a), z(b) - z(a), x(c) - x(a), z(c) - z(a))
    val area = bx * cz - cx * bz
    y(a) + ((outX * cz - cx * outZ) * (y(b) - y(a)) + (bx * outZ - outX * bz) * (y(c) - y(a))) / area
  }

  /** of what carries */
  def height(triangle: Int, atX: Double, atZ: Double): Double = {
    val drawn = surface(triangle, atX, atZ)
    val kind = kindOf(triangle)
    if (kind == RegionGroundKind.Water) Math.min(heights.bed(atX, atZ), drawn)
    else if (kind == RegionGroundKind.Stream || kind == RegionGroundKind.Basin) drawn - shallow
    else drawn
  }

  def kindOf(triangle: Int): RegionGroundKind = kindsByNumber(kinds(triangle))

  def tell(triangle: Int, atX: Double, atZ: Double, to: RegionPoint): Unit = {
    val (a, b, c) = (3 * triangle, 3 * triangle + 1, 3 * triangle + 2)
    val (bx, by, bz) = (x(b) - x(a), y(b) - y(a), z(b) - z(a))
    val (cx, cy, cz) = (x(c) - x(a), y(c) - y(a), z(c) - z(a))
    val (acrossX, acrossY, acrossZ) = (by * cz - bz * cy, bz * cx - bx * cz, bx * cy - by * cx)
    val share = Math.copySign(1 / Math.sqrt(acrossX * acrossX + acrossY * acrossY + acrossZ * acrossZ), acrossY)
    to.height = height(triangle, atX, atZ)
    to.normalX = acrossX * share
    to.normalY = acrossY * share
    to.normalZ = acrossZ * share
    to.kind = kindOf(triangle)
    to.water = surface(triangle, atX, atZ) - to.height
    to.isBridge = triangle >= firstOfBridges
  }

  /** Metres along a unit vector to the first of the triangles in a square, seen from either side; infinity if none is nearer than `within`. */
  def hit(square: Int, fromX: Double, fromY: Double, fromZ: Double, wayX: Double, wayY: Double, wayZ: Double, within: Double): Double = {
    var least = within
    var i = squares.starts(square)
    val end = squares.starts(square + 1)
    while (i < end) {
      val triangle = squares.lists(i)
      // how fast the way comes nearer to the plane of the triangle
      val over = fromY - surface(triangle, fromX, fromZ)
      val closing = over - (fromY + wayY - surface(triangle, fromX + wayX, fromZ + wayZ))
      val far = over / closing
      if (far >= 0 && far < least && has(triangle, fromX + wayX * far, fromZ + wayZ * far)) least = far
      i += 1
    }
    if (least < within) least else Double.PositiveInfinity
  }
}


private[region] object CellFloors {
  /** metres of a square, by which triangles are found */
  val side: Double = 4
  /** metres of water in a brook or a basin, of which nobody tells */
  private inline val shallow = 0.3
  /** of a triangle, so that none of two beside each other misses what is between them */
  private inline val hair = 1e-7
  private val kindsByNumber = RegionGroundKind.values
}
