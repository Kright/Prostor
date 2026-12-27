package me.kright.prostor.scene


/** Which version of its mesh an object shows.
 *
 * @param version    0 for the finest
 * @param versions   that the mesh has
 * @param error      metres by which it is off at most
 * @param pixels     the same on the finest display
 * @param nextPixels that of the next one, null after the last
 * @param eighths    of the samples of a pixel that show the next one already
 * @param isEnding   they show nothing, for the thing ends soon: [[NodeLod]]
 * @param isBeginning they alone show it, for it has just begun
 * @param ofNodes    null for what is no version by itself */
final case class VersionExplanation(version: Int, versions: Int, triangles: Int, error: Double, pixels: Double, nextPixels: Double | Null, eighths: Int, isEnding: Boolean, isBeginning: Boolean,
                                    choice: VersionChoice, ofNodes: NodeVersion | Null) derives CanEqual {
  override def toString: String = {
    val off = if (error == 0) "exact" else s"off by ${CountText.metres(error)}, ${CountText.number(pixels)} pixels"
    val next = if (nextPixels == null) "" else s", the next one by ${CountText.number(nextPixels)}"
    val switch = if (eighths == 0) "" else s"; $eighths/8 of its samples ${if (isEnding) "are gone, for it ends soon" else if (isBeginning) "are there, for it begins soon" else "show the next one"}"
    val why = choice match {
      case VersionChoice.Rule => if (versions == 1) "" else "; chosen by the distance"
      case VersionChoice.Detail(by) => s"; chosen by the distance with the detail ${CountText.number(by.lod.nn.detail)} of $by"
      case VersionChoice.Distances(by) => s"; chosen by the distances of $by: ${by.lod.nn.distances.map(CountText.metres).mkString(", ")}"
      case VersionChoice.Fixed(by) => s"; fixed by `fixVersion` of $by"
      case VersionChoice.Marking => if (versions == 1) "" else "; a marking has always the finest"
    }
    s"${MeshCounts.versionText(version, versions)}, ${CountText.of(triangles, "triangle")}, $off$next$switch$why${if (ofNodes == null) "" else s"; itself $ofNodes"}"
  }
}


object VersionExplanation {
  given CanEqual[VersionExplanation | Null, VersionExplanation | Null] = CanEqual.derived
}
