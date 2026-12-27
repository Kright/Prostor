package me.kright.prostor.scene

import scala.collection.immutable.ArraySeq

/** What one view of a scene draws.
 *
 * @param isShown    some of it is on a screen, or in the glass of a mirror
 * @param objects    that are drawn
 * @param switching  of them, by a part of the samples: between two versions, or soon to end or just begun
 * @param beyond     how many are not drawn, by the side of the view that they are the farthest beyond
 * @param notForKind how many are not for such views: [[Scene.seenIn]]
 * @param ended      how many are farther than the end of their [[NodeLod]]
 * @param notBegun   how many are nearer than its begin
 * @param covered    how many are behind other things, and so are not drawn: [[Scene.skipsCovered]]
 * @param coveredTriangles that they have
 * @param meshlets   that are drawn of the objects that go by pieces: [[Scene.cullsMeshlets]]
 * @param meshletsLeftOut  of the same objects
 * @param trianglesLeftOut that these have
 * @param buckets    that draw something, the dearest first
 * @param meshes     the same */
final case class ViewCounts(name: String, kind: ViewKind, isShown: Boolean, objects: Int, switching: Int, beyond: ArraySeq[(side: ViewSide, objects: Int)],
                            notForKind: Int, ended: Int, notBegun: Int, covered: Int, coveredTriangles: Long,
                            meshlets: Int, meshletsLeftOut: Int, trianglesLeftOut: Long, buckets: ArraySeq[BucketCounts], meshes: ArraySeq[MeshCounts]) derives CanEqual {
  /** commands of the pass of colour; the depth draws the solid ones once more */
  def draws: Int = buckets.map(_.draws).sum

  /** of the pass of colour too */
  def triangles: Long = buckets.map(_.triangles).sum

  /** those of the finest versions first */
  def trianglesByVersion: ArraySeq[Long] = {
    val sums = new Array[Long](meshes.map(_.version + 1).maxOption.getOrElse(0))
    meshes.foreach(mesh => sums(mesh.version) += mesh.triangles)
    ArraySeq.unsafeWrapArray(sums)
  }

  /** with the dearest of [[meshes]] */
  override def toString: String = {
    val total = CountText.sentence(ArraySeq(CountText.of(triangles, "triangle"), CountText.of(draws, "draw"), s"${CountText.of(switching)} between two versions"))
    val left = CountText.sentence(beyond.map((side, objects) => s"${CountText.of(objects)} ${side.text}") ++
      ArraySeq(s"${CountText.of(notForKind)} not for such views", s"${CountText.of(ended)} past their end", s"${CountText.of(notBegun)} before their begin"))
    val behind = if (covered == 0) "" else s"${CountText.of(covered, "object")} of ${CountText.of(coveredTriangles, "triangle")} behind other things"
    val lines = ArraySeq.newBuilder[String]
    lines += s"$name: ${CountText.of(objects, "object")} drawn${if (isShown) "" else ", on no screen: for the glare"}${if (objects > 0) s": $total" else ""}"
    if (behind.nonEmpty) lines += s"  not drawn: $behind"
    if (meshlets + meshletsLeftOut > 0) {
      lines += s"  pieces: ${CountText.of(meshlets)} drawn, ${CountText.of(meshletsLeftOut)} of ${CountText.of(trianglesLeftOut, "triangle")} left out"
    }
    if (left.nonEmpty) lines += s"  not drawn: $left"
    if (trianglesByVersion.size > 1) lines += s"  triangles by version: ${trianglesByVersion.map(CountText.of(_)).mkString(", ")}"
    lines ++= buckets.map(bucket => s"  $bucket")
    lines ++= meshes.take(ViewCounts.mostMeshesInText).map(mesh => s"  $mesh")
    if (meshes.size > ViewCounts.mostMeshesInText) lines += s"  and ${meshes.size - ViewCounts.mostMeshesInText} more versions of meshes"
    lines.result().mkString("\n")
  }
}


private[scene] object ViewCounts {
  inline val mostMeshesInText = 6
}
