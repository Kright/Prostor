package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.scatter.ScatterCells

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Places for things of your own on a [[Land]], for `app.load(file, places)`: mushrooms, tents, lamps. */
object Scatter {
  /** Those in a box, by its x and z: what stands there is the same whatever box is asked for. On any thread.
   *
   * @param spacing of a grid with one place in each cell, metres
   * @param chance  0 to 1, by what the land is there; of several calls on one thread
   * @return on the ground, upright, turned at random, by 0.7 to 1.3 of the size */
  def apply(land: Land, spacing: Double, seed: Int = 1)(box: Pga3dAABB)(chance: LandPoint => Double): FlatArray[Placement] = {
    require(spacing > 0, s"things $spacing m apart")
    val cells = new ScatterCells(spacing, seed)
    val point = new LandPoint
    val found = ArrayBuffer.empty[Placement]
    for (row <- cells.of(box.min.z) to cells.of(box.max.z); column <- cells.of(box.min.x) to cells.of(box.max.x)) {
      val (x, z) = (cells.x(column, row), cells.z(column, row))
      if (x >= box.min.x && x < box.max.x && z >= box.min.z && z < box.max.z) {
        land.at(x, z, point)
        if (cells.luck(column, row) < chance(point)) found += Placement.at(x, point.height, z, cells.yaw(column, row), cells.scale(column, row))
      }
    }
    FlatArray.from(found.to(ArraySeq))
  }
}
