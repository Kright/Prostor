package me.kright.prostor.bench.world

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** A square of the world: a model of its own, and what it shares with others.
 *
 * @param place  of the zero of its model, on whole metres
 * @param stands without lamps
 * @param posts  each with a lamp */
final class WorldTile(val column: Int, val row: Int, val kind: TileKind, val place: Placement, val box: Pga3dAABB,
                      val stands: ArraySeq[TileStands], val posts: TileStands) {
  val name: String = s"tile-$column-$row"

  /** metres on the ground from a point to it, 0 over it */
  def distanceTo(point: Pga3dPoint): Double = {
    val x = Math.max(0, Math.max(box.min.x - point.x, point.x - box.max.x))
    val z = Math.max(0, Math.max(box.min.z - point.z, point.z - box.max.z))
    Math.sqrt(x * x + z * z)
  }

  override def toString: String = name
}
