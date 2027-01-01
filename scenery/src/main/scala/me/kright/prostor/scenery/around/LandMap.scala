package me.kright.prostor.scenery.around

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.region.{GroundLine, GroundShape, PointGrid}

/** What the ground is at points of a square net. What is filled later lies on what was there.
 *
 * @param x    of the first column, z of the first row, metres
 * @param step from point to point */
final class LandMap(val x: Double, val z: Double, val step: Double, val columns: Int, val rows: Int) {
  /** numbers of [[LandUse]] */
  val points: PointGrid = new PointGrid(x, z, step, columns, rows)

  def apply(column: Int, row: Int): LandUse = LandUse.fromOrdinal(points(column, row))

  def update(column: Int, row: Int, use: LandUse): Unit = points.values(row * columns + column) = use.ordinal.toByte

  /** at the nearest point */
  def at(atX: Double, atZ: Double): LandUse =
    apply(Math.clamp(Math.round((atX - x) / step), 0, columns - 1), Math.clamp(Math.round((atZ - z) / step), 0, rows - 1))

  /** the first one at a place or to the east of it, [[columns]] where there is none */
  def columnFrom(atX: Double): Int = Math.clamp(Math.ceil((atX - x) / step).toLong, 0, columns)

  /** or to the south */
  def rowFrom(atZ: Double): Int = Math.clamp(Math.ceil((atZ - z) / step).toLong, 0, rows)

  def has(use: LandUse): Boolean = points.values.contains(use.ordinal.toByte)

  def fillAll(use: (Double, Double) => LandUse): Unit =
    for (row <- FastRange(rows); column <- FastRange(columns)) update(column, row, use(x + column * step, z + row * step))

  def fill(shape: GroundShape, use: LandUse): Unit = points.fill(shape, use.ordinal.toByte)

  /** a band of a width, of one point at least */
  def draw(line: GroundLine, width: Double, use: LandUse): Unit = points.draw(line, width, use.ordinal.toByte)
}
