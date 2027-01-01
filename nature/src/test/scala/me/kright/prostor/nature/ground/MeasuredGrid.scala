package me.kright.prostor.nature.ground

import me.kright.prostor.nature.Land

import scala.util.Random

/** a [[RayGrid]] with its middle near a place, of heights asked from the land as a window does */
final class MeasuredGrid(land: Land, number: Int, x: Double, z: Double) {
  private[nature] val grid = new RayGrid(land, number)
  private val column = Math.round(x / grid.cell).toInt - RayGrid.cells / 2
  private val row = Math.round(z / grid.cell).toInt - RayGrid.cells / 2
  private val texel = WindowLevel.texelOf(grid.level)
  grid.measure(column, row, (i, j) => land.heightAround(i * texel, j * texel).toFloat)

  def placeIn(random: Random): (x: Double, z: Double) =
    (x = (column + random.between(0.0, RayGrid.cells.toDouble)) * grid.cell, z = (row + random.between(0.0, RayGrid.cells.toDouble)) * grid.cell)

  def height(x: Double, z: Double): Double = at(x, z)(grid.heights(_))

  def litHeight(x: Double, z: Double): Double = at(x, z)(i => grid.heights(i) + grid.ups(i))

  /** in its triangles */
  private def at(x: Double, z: Double)(value: Int => Double): Double = {
    val (across, along) = (x / grid.cell - column, z / grid.cell - row)
    val (i, j) = (Math.min(across.toInt, RayGrid.cells - 1), Math.min(along.toInt, RayGrid.cells - 1))
    val (fx, fz) = (across - i, along - j)
    val near = j * RayGrid.corners + i
    val (a, far) = (value(near), value(near + RayGrid.corners + 1))
    if (fx > fz) a + (value(near + 1) - a) * fx + (far - value(near + 1)) * fz
    else a + (value(near + RayGrid.corners) - a) * fz + (far - value(near + RayGrid.corners)) * fx
  }
}
