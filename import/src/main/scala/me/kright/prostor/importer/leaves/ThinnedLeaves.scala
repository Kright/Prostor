package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dTriangle

/**
 * Fewer leaves in place of a cloud.
 *
 * @param sources   which leaf of the cloud each was
 * @param isTurned  whether it is turned over
 * @param isGrown   whether it stands for others too, so is larger and moved; else it is as it was
 * @param moved     metres, how far the leaves have moved, the root of the mean square over the area seen
 * @param lost      by how much they cover more or less than the cloud, the root of the mean square over directions, as a share
 * @param lightLost by how much they are brighter or darker, likewise
 * @param factor    by which the grown ones differ from the area of their groups, for they hide each other in another way
 */
final class ThinnedLeaves(val sources: Array[Int], val isTurned: Array[Boolean], val isGrown: Array[Boolean], val triangles: FlatArray[Pga3dTriangle],
                          val moved: Double, val lost: Double, val lightLost: Double, val factor: Double) {
  def size: Int = sources.length
}
