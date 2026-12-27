package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/**
 * Gives a cloud of leaves versions of fewer and larger ones, each of half as many: one leaf stands for a group, in the middle of it, enlarged to the
 * area that the group shows. It is the one that keeps the light of the whole closest to what it was; the next version chooses among those of this.
 */
final class LeafThinner(cloud: LeafCloud) {
  private val coverage = LeafCoverage(cloud)
  private val visibility = LeafVisibility(cloud)
  // no leaf is worth nothing: some may be seen from nowhere
  private val weights = visibility.ofLeaves.map(_ + 1e-3 * coverage.mean / cloud.size)

  /** from the finest: while the leaves have moved no farther than that, are no fewer, and from each side cover as much as the cloud does and are as bright */
  def versions(farthest: Double, fewest: Int): ArraySeq[ThinnedLeaves] = {
    val result = ArraySeq.newBuilder[ThinnedLeaves]
    if (coverage.mean > 0.0) {
      var depth = LeafThinner.deepestFor(cloud.size)
      val groups = LeafGroups(cloud, weights, depth)
      var version = next(groups, depth, groups.order, factor = 1.0)
      while (depth >= 0 && 1 << depth >= fewest && version.moved <= farthest && isLike(version)) {
        result += version
        depth -= 1
        if (depth >= 0) version = next(groups, depth, version.sources, version.factor)
      }
    }
    result.result()
  }

  private def isLike(version: ThinnedLeaves): Boolean =
    version.lost <= LeafThinner.largestLoss && version.lightLost <= LeafThinner.largestLightLoss

  /** All leaves are made larger or smaller by one factor, until they cover as much as the cloud does: they hide each other in another way. */
  private def next(groups: LeafGroups, depth: Int, candidates: Array[Int], factor: Double): ThinnedLeaves = {
    val chosen = ChosenLeaves(cloud, weights, groups.order, groups.endsAt(depth), candidates)
    var fitted = factor
    var leaves = chosen.placed(fitted)
    var covered = LeafCoverage(leaves)
    var rounds = 0
    while (rounds < LeafThinner.mostFittingRounds && covered.mean > 0.0 && Math.abs(covered.mean / coverage.mean - 1) > 0.01) {
      val lacking = coverage.mean / covered.mean
      // more than in proportion, for what grows also hides more
      fitted *= lacking * Math.sqrt(lacking)
      leaves = chosen.placed(fitted)
      covered = LeafCoverage(leaves)
      rounds += 1
    }
    val lightLost = LeafVisibility(leaves).lightDifferenceTo(visibility)
    ThinnedLeaves(chosen.sources, chosen.isTurned, chosen.growths.map(_ != 1.0), leaves.triangles, chosen.moved,
      covered.differenceTo(coverage), lightLost, fitted)
  }
}

object LeafThinner {
  /** a lawn of 64 blades has them reach out of it and covers 1.4 of what it did from the side: 0.18 by this measure, 0.04 while it is well */
  inline val largestLoss = 0.06

  /** crowns of 64 leaves are at 0.11, and each is brighter or darker than it was by 0.13; those of 128 are at 0.075, by 0.065 */
  inline val largestLightLoss = 0.09
  private inline val mostFittingRounds = 3
  private inline val largestShareOfLeaves = 0.7

  /** of the first version */
  private def deepestFor(leaves: Int): Int = {
    val most = (largestShareOfLeaves * leaves).toInt
    31 - Integer.numberOfLeadingZeros(Math.max(1, most))
  }

  /**
   * The leaf with its middle in the given place and its area so many times larger. A narrow one grows across first, until it is as high as an
   * equilateral triangle is: many blades of grass make a wide one, not a long one.
   */
  def grown(leaf: Pga3dTriangle, center: Pga3dPoint, times: Double): Pga3dTriangle = {
    val (ab, bc, ca) = (leaf.ab, leaf.bc, leaf.a - leaf.c)
    val longest = if (ab.normSquare >= bc.normSquare && ab.normSquare >= ca.normSquare) ab else if (bc.normSquare >= ca.normSquare) bc else ca
    val along = longest.normalizedByNorm
    val height = 2 * leaf.area / longest.norm
    val across = Math.clamp(Math.sqrt(0.75) * longest.norm / height, 1.0, Math.max(1.0, times))
    val even = Math.sqrt(times / across)
    leaf.map { corner =>
      val arm = corner - leaf.center
      val armAlong = along * arm.antiDotI(along)
      center + armAlong * even + (arm - armAlong) * (even * across)
    }
  }
}
