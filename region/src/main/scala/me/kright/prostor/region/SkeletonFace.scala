package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray

/** What the front of one edge has swept, as [[StraightSkeleton]] gives it.
 *
 * @param edge    its number among those of all rings, one ring after another; an edge begins at the point of its number
 * @param stage   in which it was swept
 * @param corners counterclockwise as seen from above, the first two on the edge or, in a later stage, where the one before has ended; of an edge that stood still all lie on it
 * @param ways    metres that the front has gone when it was at a corner */
final class SkeletonFace(val edge: Int, val stage: Int, val corners: FlatArray[GroundPoint], val ways: Array[Double]) {
  def area: Double = GroundShape.signedArea(corners)
}
