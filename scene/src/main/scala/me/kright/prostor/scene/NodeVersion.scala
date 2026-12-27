package me.kright.prostor.scene


/** Which of the versions that are nodes a thing is.
 *
 * @param number 0 for the finest
 * @param by     the node whose children they are: [[NodeLod]]`.childrenAreVersions` */
final case class NodeVersion(number: Int, count: Int, by: SceneNode) derives CanEqual {
  override def toString: String =
    s"${MeshCounts.versionText(number, count)} among the nodes of $by, by its distances ${by.lod.nn.distances.map(CountText.metres).mkString(", ")}"
}


object NodeVersion {
  given CanEqual[NodeVersion | Null, NodeVersion | Null] = CanEqual.derived
}
