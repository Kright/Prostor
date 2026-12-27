package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/**
 * One leaf for each group. What a choice has changed in the light of the whole goes on to the next group, which makes good for it.
 *
 * @param weights    what is seen of each leaf
 * @param order      leaves, group after group
 * @param ends       where the groups end in `order`
 * @param candidates leaves in the same order, some for each group
 */
final class ChosenLeaves(cloud: LeafCloud, weights: Array[Double], order: Array[Int], ends: Array[Int], candidates: Array[Int]) {
  val sources: Array[Int] = new Array[Int](ends.length)
  val isTurned: Array[Boolean] = new Array[Boolean](ends.length)

  /** the area of a group to that of the leaf chosen, 1 where it is alone */
  val growths: Array[Double] = new Array[Double](ends.length)
  val centers: FlatArray[Pga3dPoint] = FlatArray[Pga3dPoint](ends.length)

  /** metres, from the leaves to the middles of their groups, the root of the mean square by weight */
  val moved: Double = choose()

  /** the leaves chosen in the places of their groups; one turned over has the opposite normal here, which is lit alike */
  def placed(factor: Double): LeafCloud = {
    val triangles = FlatArray[Pga3dTriangle](ends.length)
    val normals = FlatArray[Pga3dVector](ends.length)
    for (group <- FastRange(ends.length)) {
      val leaf = cloud.triangles(sources(group))
      val normal = cloud.normals(sources(group))
      triangles(group) = if (growths(group) == 1.0) leaf else LeafThinner.grown(leaf, centers(group), growths(group) * factor)
      normals(group) = if (isTurned(group)) -normal else normal
    }
    LeafCloud(triangles, normals, cloud.opacity, cloud.isTwoSided)
  }

  private def choose(): Double = {
    val owed, left, least = LeafLight(cloud.isTwoSided)
    val groupOf = new Array[Int](cloud.size)
    for (group <- FastRange(ends.length); i <- FastRange(startOf(group), ends(group))) {
      groupOf(order(i)) = group
    }

    var movedSquares = 0.0
    var next = 0
    for (group <- FastRange(ends.length)) {
      var weight, x, y, z, heaviest = 0.0
      for (i <- FastRange(startOf(group), ends(group))) {
        val leaf = order(i)
        val center = cloud.centers(leaf)
        weight += weights(leaf)
        x += weights(leaf) * center.x
        y += weights(leaf) * center.y
        z += weights(leaf) * center.z
        owed.add(cloud.facings(leaf), cloud.normals(leaf), weights(leaf))
      }
      centers(group) = Pga3dPoint(x / weight, y / weight, z / weight)
      for (i <- FastRange(startOf(group), ends(group))) {
        movedSquares += weights(order(i)) * (cloud.centers(order(i)) - centers(group)).normSquare
      }

      val first = next
      while (next < candidates.length && groupOf(candidates(next)) == group) {
        heaviest = Math.max(heaviest, weights(candidates(next)))
        next += 1
      }
      var smallest = Double.PositiveInfinity

      def attempt(leaf: Int, turned: Boolean): Unit = {
        left.set(owed)
        left.add(cloud.facings(leaf), cloud.normals(leaf), if (turned) weight else -weight)
        val rest = left.normSquare
        if (rest < smallest) {
          smallest = rest
          least.set(left)
          sources(group) = leaf
          isTurned(group) = turned
        }
      }

      for (i <- FastRange(first, next)) {
        val leaf = candidates(i)
        // one hardly seen would have to grow out of all proportion
        if (weights(leaf) >= 0.5 * heaviest) {
          attempt(leaf, turned = false)
          if (cloud.isTwoSided && ends(group) - startOf(group) > 1) attempt(leaf, turned = true)
        }
      }
      owed.set(least)
      growths(group) = weight / weights(sources(group))
    }
    Math.sqrt(movedSquares / weights.sum)
  }

  private def startOf(group: Int): Int = if (group == 0) 0 else ends(group - 1)
}
