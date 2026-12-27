package me.kright.prostor.scene


/** What a view draws of one [[DrawBucket]].
 *
 * @param draws one for each blended object, else one for each version of a mesh among 64 neighbours of the scene */
final case class BucketCounts(bucket: DrawBucket, objects: Int, draws: Int, triangles: Long) derives CanEqual {
  override def toString: String = s"$bucket: ${CountText.of(objects, "object")}, ${CountText.of(draws, "draw")}, ${CountText.of(triangles, "triangle")}"
}
