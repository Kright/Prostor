package me.kright.prostor.model

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import java.lang.foreign.Arena
import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq

/** A ground: heights over a level grid, metres. What is drawn of it, [[tiles]], and what stands on it agree: [[height]] is that of the same triangles.
 *
 * Beyond the grid the ground goes on level from its edge.
 *
 * @param x       of the first column
 * @param z       of the first row
 * @param cell    from a column to the next, and from a row to the next
 * @param heights by the row along +z, then by the column along +x */
final class HeightMap(val x: Double, val z: Double, val cell: Double, val heights: ArrayView2dFlat[Double]) {
  require(cell > 0 && rows > 1 && columns > 1, s"a height map of $rows x $columns heights, $cell m apart")
  for (row <- FastRange(rows); column <- FastRange(columns)) {
    if (!(Math.abs(heights(row, column)) < Double.PositiveInfinity)) throw new IllegalArgumentException(s"a height map: the height of row $row, column $column is ${heights(row, column)}")
  }

  def rows: Int = heights.shape0

  def columns: Int = heights.shape1

  def height(x: Double, z: Double): Double = {
    val (u, v) = (across(x), along(z))
    val (column, row) = (Math.min(u.toInt, columns - 2), Math.min(v.toInt, rows - 2))
    val (right, down) = (u - column, v - row)
    val (corner, opposite) = (heights(row, column), heights(row + 1, column + 1))
    if (right > down) {
      val beside = heights(row, column + 1)
      corner + (beside - corner) * right + (opposite - beside) * down
    } else {
      val under = heights(row + 1, column)
      corner + (under - corner) * down + (opposite - under) * right
    }
  }

  /** as it is lit: goes over from cell to cell; its `y` is 1 where the ground is level, 0.7 on a slope of 45 degrees */
  def normal(x: Double, z: Double): Pga3dVector = {
    val (u, v) = (across(x), along(z))
    val (column, row) = (Math.min(u.toInt, columns - 2), Math.min(v.toInt, rows - 2))
    val (right, down) = (u - column, v - row)
    ((normalAt(row, column) * (1 - right) + normalAt(row, column + 1) * right) * (1 - down) +
      (normalAt(row + 1, column) * (1 - right) + normalAt(row + 1, column + 1) * right) * down).normalizedByNorm
  }

  /** The ground as meshes, for the parts of **one** node: an import makes versions of each and keeps their common edges, so no crack opens between a near tile and a far one.
   * uv are metres from the first row and column. One that is not to be seen is left out by its box: `tiles("land").filter(_.box.max.y > 0)`.
   *
   * @param cells along a side of a tile; what is culled and gets coarser at once */
  def tiles(name: String, cells: Int = 64)(using Arena): ArraySeq[Mesh] = {
    require(cells > 0, s"tiles of $cells cells")
    for (row <- ArraySeq.from(0 until rows - 1 by cells); column <- 0 until columns - 1 by cells)
      yield tile(s"$name $row $column", row, column, Math.min(cells, rows - 1 - row), Math.min(cells, columns - 1 - column))
  }

  private def tile(name: String, firstRow: Int, firstColumn: Int, down: Int, right: Int)(using Arena): Mesh = {
    val side = right + 1
    val count = (down + 1) * side
    val (places, normals, uvs) = (FlatArray[Pga3dPoint](count), FlatArray[Pga3dVector](count), FlatArray[Uv](count))
    for (vertex <- FastRange(count)) {
      val (row, column) = (firstRow + vertex / side, firstColumn + vertex % side)
      places(vertex) = Pga3dPoint(x + column * cell, heights(row, column), z + row * cell)
      normals(vertex) = normalAt(row, column)
      uvs(vertex) = Uv(column * cell, row * cell)
    }
    val triangles = Array.tabulate(down * right) { i =>
      val corner = i / right * side + i % right
      Array(corner, corner + side, corner + side + 1, corner, corner + side + 1, corner + 1)
    }.flatten
    Mesh(name, places, triangles, uvs, normals)
  }

  /** by the neighbours on both sides, at an edge by the one there is */
  private def normalAt(row: Int, column: Int): Pga3dVector = {
    val (left, right) = (Math.max(column - 1, 0), Math.min(column + 1, columns - 1))
    val (up, down) = (Math.max(row - 1, 0), Math.min(row + 1, rows - 1))
    Pga3dVector((heights(row, left) - heights(row, right)) / (right - left), cell, (heights(up, column) - heights(down, column)) / (down - up)).normalizedByNorm
  }

  private def across(x: Double): Double = Math.clamp((x - this.x) / cell, 0.0, columns - 1.0)

  private def along(z: Double): Double = Math.clamp((z - this.z) / cell, 0.0, rows - 1.0)
}


object HeightMap {
  /** a square around zero, `half` metres to each side at least
   *
   * @param height by x and z; called by several threads */
  def around(half: Double, cell: Double)(height: (Double, Double) => Double): HeightMap = {
    require(half > 0 && cell > 0, s"a height map to $half m from zero by $cell m")
    val cells = 2 * Math.ceil(half / cell - 1e-9).toInt
    val from = -cells / 2 * cell
    val heights = ArrayView2dFlat[Double](cells + 1, cells + 1)
    IntStream.rangeClosed(0, cells).nn.parallel().nn.forEach { row =>
      for (column <- FastRange(cells + 1)) heights(row, column) = height(from + column * cell, from + row * cell)
    }
    new HeightMap(from, from, cell, heights)
  }
}
