package me.kright.prostor.nature.scatter

import me.kright.prostor.nature.LandPoint

/** What stands in a cell; asked by several threads at once. */
private[nature] trait ScatterRule {
  /** @param luck   0 to 1, it stands there below the chance of the place
   *  @param choice 0 to 1, for one of several
   *  @return the number of its model, -1 for nothing */
  def modelAt(x: Double, z: Double, point: LandPoint, luck: Double, choice: Double): Int
}
