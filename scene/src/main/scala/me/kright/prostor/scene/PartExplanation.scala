package me.kright.prostor.scene

import scala.collection.immutable.ArraySeq

/** What becomes of a mesh with one material at a node.
 *
 * @param objects  the part is repeated so many times
 * @param distance from the eye to the centre of the nearest of them, metres
 * @param pixels   that it is wide on the finest display, by the ball around it
 * @param hiddenBy the nearest node with `show(node, false)`; null if none hides it
 * @param version  of the nearest; null for what is hidden or past its end
 * @param notes    what else may keep it from being seen as it is meant */
final case class PartExplanation(node: SceneNode, mesh: String, material: String, bucket: DrawBucket, objects: Int, distance: Double, pixels: Double,
                                 hiddenBy: SceneNode | Null, version: VersionExplanation | Null, views: ArraySeq[ViewExplanation], caster: CasterState,
                                 notes: ArraySeq[String]) derives CanEqual {
  /** in any view, a mirror too */
  def isDrawn: Boolean = views.exists(_.verdict.isDrawn)

  override def toString: String = {
    val size = if (pixels < 1) "smaller than a pixel" else if (pixels.isInfinite) "around the eye" else s"${CountText.number(pixels)} pixels wide"
    val times = if (objects > 1) s", ${CountText.of(objects)} times" else ""
    val lines = ArraySeq.newBuilder[String]
    lines += s"$node: '$mesh' of the material '$material'$times, ${CountText.metres(distance)} from the eye, $size"
    if (hiddenBy != null) lines += s"  hidden by `show` of $hiddenBy"
    if (version != null) lines += s"  $version"
    lines ++= views.map(view => s"  $view")
    lines ++= notes.map(note => s"  $note")
    lines += s"  $bucket; ${caster.text}"
    lines.result().mkString("\n")
  }
}
