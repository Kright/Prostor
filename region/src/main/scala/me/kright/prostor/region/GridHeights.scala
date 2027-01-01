package me.kright.prostor.region

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.HeightMap

/** Heights in the points of a grid, one for the ground and the same for the water.
 *
 * @param beds   the ground with beds in it, by the water 1 m over it at least
 * @param waters the level of the nearest water, never over dry ground; `beds` itself where there is none */
final class GridHeights(val beds: HeightMap, val waters: HeightMap, val waterLevel: Double) extends RegionHeights {
  require(beds.x == waters.x && beds.z == waters.z && beds.cell == waters.cell && beds.rows == waters.rows && beds.columns == waters.columns, "ground and water have one grid")

  override def bed(x: Double, z: Double): Double = beds.height(x, z)

  override def bedNormal(x: Double, z: Double): Pga3dVector = beds.normal(x, z)

  override def water(x: Double, z: Double): Double = waters.height(x, z)

  override def land(x: Double, z: Double): Double = {
    val under = beds.height(x, z)
    val (column, row) = (Math.clamp((x - beds.x) / beds.cell, 0.0, beds.columns - 1.001).toInt, Math.clamp((z - beds.z) / beds.cell, 0.0, beds.rows - 1.001).toInt)
    def isWet(row: Int, column: Int): Boolean = beds.heights(row, column) < waters.heights(row, column) - RegionHeights.leastDeep
    if (isWet(row, column) || isWet(row, column + 1) || isWet(row + 1, column) || isWet(row + 1, column + 1)) Math.max(under, waters.height(x, z) + 1) else under
  }
}
