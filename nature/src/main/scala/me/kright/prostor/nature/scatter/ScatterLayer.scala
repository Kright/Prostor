package me.kright.prostor.nature.scatter

import me.kright.prostor.nature.{Land, LandPoint}

/** Things of one spacing on a land.
 *
 * @param end metres from the eye to which they are drawn */
private[nature] final class ScatterLayer(val land: Land, val cells: ScatterCells, val end: Double, val rule: ScatterRule) {
  /** @param point is told of the place
   *  @return the number of its model, -1 for nothing */
  def modelAt(column: Int, row: Int, point: LandPoint): Int = {
    val x = cells.x(column, row)
    val z = cells.z(column, row)
    land.at(x, z, point)
    rule.modelAt(x, z, point, cells.luck(column, row), cells.choice(column, row))
  }
}
