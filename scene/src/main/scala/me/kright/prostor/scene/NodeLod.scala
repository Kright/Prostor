package me.kright.prostor.scene

import scala.collection.immutable.ArraySeq

/** Where a node is drawn, and how the versions of its meshes are chosen in another way than the others of its scene, for [[Scene.lod]]. Distances are metres from the eye to the ball around a thing.
 *
 * @param detail    a factor on the errors that the [[LodRule]] sees: with 2 each version stays up to twice the distance, with 0.5 up to half of it.
 *                  A rule of one's own finds it in `object.detail` too
 * @param begin     from here on all of it is drawn, nearer nothing, in no kind of view
 * @param end       from here on nothing of it is drawn; infinite for a thing that stays
 * @param band      the thing comes softly over the last such share of `begin` and goes so over that of `end`, by samples of a pixel, as a version gives way to the next one; so does each version by `distances`.
 *                  0 for at once, as it always is with one sample a pixel and for what is blended
 * @param distances from each of them on the next version is shown, whatever the rule and the errors say; `detail` is a factor on them. Empty for the rule.
 *                  With more versions the last ones are never shown, with fewer the last one stays
 * @param childrenAreVersions the `distances` are of the nodes right below, each with meshes and materials of its own, and not of the versions of a mesh: the first of them is the finest. All are
 *                  measured to the ball around all of them, so there is always one, and two share the samples of a pixel as two versions of a mesh do */
final case class NodeLod(detail: Double = 1, begin: Double = 0, end: Double = Double.PositiveInfinity, band: Double = 0.1, distances: ArraySeq[Double] = ArraySeq.empty,
                         childrenAreVersions: Boolean = false) derives CanEqual {
  require(detail > 0 && detail < Double.PositiveInfinity, s"the detail of a node is above 0, not $detail")
  require(begin >= 0 && begin < Double.PositiveInfinity, s"a thing begins at a distance of 0 or more, not $begin")
  require(end > begin, s"a thing ends farther away than it begins, at $begin, not at $end")
  require(band >= 0 && band <= 1, s"the band is a share of the distance, 0 to 1, not $band")
  require(distances.size <= NodeLod.mostDistances, s"a node has at most ${NodeLod.mostDistances} distances, not ${distances.size}")
  for (i <- distances.indices) {
    require(distances(i) < Double.PositiveInfinity && distances(i) > (if (i == 0) 0.0 else distances(i - 1)), s"distances of versions grow from above 0, not ${distances.mkString(", ")}")
  }

  /** those of the meshes, `detail` in them */
  private[scene] def distanceOfMesh(i: Int): Double = if (childrenAreVersions) Double.PositiveInfinity else distanceOf(i)

  /** the version `i + 1` is shown from it on, infinite for none */
  private[scene] def distanceOf(i: Int): Double = if (i < distances.size) distances(i) * detail else Double.PositiveInfinity
}


object NodeLod {
  /** so many are in an [[ObjectLod]] */
  inline val mostDistances = 4

  /** of a node that says nothing */
  val ofScene: NodeLod = NodeLod()

  given CanEqual[NodeLod | Null, NodeLod | Null] = CanEqual.derived
}
