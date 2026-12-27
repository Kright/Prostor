package me.kright.prostor.scene

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** Why something is seen or not: [[Scene.explain]]. Nothing here says how bright it is.
 *
 * @param place of the node in the world; null if it is not in the scene
 * @param box   [[SceneNode.box]]
 * @param views named as in those of [[parts]]
 * @param parts of the node and of all below it, the largest on the displays first
 * @param notes of who has brought it into the scene */
final case class SceneExplanation(node: SceneNode, standing: NodeStanding, place: Placement | Null, box: Pga3dAABB | Null, views: ArraySeq[String],
                                  parts: ArraySeq[PartExplanation], notes: ArraySeq[String] = ArraySeq.empty) derives CanEqual {
  /** on some screen, before other things of the scene */
  def isSeen: Boolean = parts.exists(_.views.exists(_.verdict == ViewVerdict.Seen))

  /** what holds for all of it, then the largest of [[parts]] */
  override def toString: String = {
    val text = ArraySeq.newBuilder[String]
    text += s"$node $summary"
    text ++= notes.map(note => s"  $note")
    if (parts.size > 1 && parts.exists(_.hiddenBy == null)) text ++= views.map(view => s"  $view: ${inView(view)}")
    text ++= parts.take(SceneExplanation.mostPartsInText).map(_.toString)
    if (parts.size > SceneExplanation.mostPartsInText) text += s"and ${parts.size - SceneExplanation.mostPartsInText} smaller parts: ask about a node below"
    text.result().mkString("\n")
  }

  private def summary: String = standing match {
    case NodeStanding.Removed => "is not in the scene: it is removed, or its model is closed"
    case NodeStanding.InAnotherScene => "stands in another scene"
    case NodeStanding.InScene =>
      val at = place.nn.pose.origin
      val where = s"stands at ${ArraySeq(at.x, at.y, at.z).map(CountText.number).mkString(" ")}"
      val hidden = parts.count(_.hiddenBy != null)
      if (parts.isEmpty) s"$where, and there is nothing to draw at it or below it"
      else if (hidden == parts.size) s"$where and is hidden by `show` of ${parts.map(_.hiddenBy).distinct.mkString(", ")}"
      else s"$where, ${if (parts.size == 1) "1 part" else s"${parts.size} parts"}${if (hidden > 0) s", $hidden of them hidden" else ""}$size"
  }

  private def size: String = if (box == null) "" else {
    val sides = box.max - box.min
    s", ${ArraySeq(sides.x, sides.y, sides.z).map(CountText.number).mkString(" x ")} m${if (place.nn.scale == 1) "" else s" by the scale ${CountText.number(place.nn.scale)}"}"
  }

  private def inView(view: String): String = {
    val answers = parts.flatMap(_.views.find(_.view == view))
    val drawn = answers.filter(_.verdict.isDrawn)
    if (drawn.isEmpty) nearest(answers).text
    else {
      val kinds = drawn.groupBy(_.verdict).toSeq.sortBy(_._1.ordinal)
      val counts = kinds.map((verdict, ofVerdict) => s"${ofVerdict.size} ${SceneExplanation.summaryOf(verdict)}")
      s"${counts.mkString(", ")}${if (drawn.size < answers.size) s", ${answers.size - drawn.size} not drawn" else ""}"
    }
  }

  private def nearest(answers: ArraySeq[ViewExplanation]): ViewExplanation = answers.minBy(_.verdict match {
    case ViewVerdict.Beyond(_, metres) => metres
    case _ => Double.PositiveInfinity
  })
}


object SceneExplanation {
  private inline val mostPartsInText = 8

  private[scene] def without(node: SceneNode, standing: NodeStanding): SceneExplanation =
    SceneExplanation(node, standing, place = null, box = null, views = ArraySeq.empty, parts = ArraySeq.empty)

  private def summaryOf(verdict: ViewVerdict): String = verdict match {
    case ViewVerdict.Seen => "seen"
    case ViewVerdict.Covered => "behind other things"
    case ViewVerdict.Pixelless => "without a pixel"
    case ViewVerdict.OffScreen => "on no screen, for the glare"
    case _ => "drawn"
  }
}
