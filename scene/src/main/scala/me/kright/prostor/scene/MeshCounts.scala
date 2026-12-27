package me.kright.prostor.scene


/** What a view draws of one version of a mesh; an object between two versions is counted in both.
 *
 * @param version  0 for the finest
 * @param versions that the mesh has */
final case class MeshCounts(mesh: String, version: Int, versions: Int, objects: Int, triangles: Long) derives CanEqual {
  override def toString: String =
    s"'$mesh', ${MeshCounts.versionText(version, versions)}: ${CountText.of(objects, "object")}, ${CountText.of(triangles, "triangle")}"
}


private[scene] object MeshCounts {
  def versionText(version: Int, versions: Int): String = if (versions == 1) "its only version" else s"version $version of 0 to ${versions - 1}"
}
