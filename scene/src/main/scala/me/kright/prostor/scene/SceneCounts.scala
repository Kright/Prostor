package me.kright.prostor.scene

import scala.collection.immutable.ArraySeq

/** What a scene draws for one viewpoint, by [[Scene.count]].
 *
 * @param objects that stand in it
 * @param hidden  of them, by [[Scene.show]] */
final case class SceneCounts(objects: Int, hidden: Int, views: ArraySeq[ViewCounts]) derives CanEqual {
  def displays: ArraySeq[ViewCounts] = views.filter(view => view.kind == ViewKind.Display && view.isShown)

  /** what is drawn for the glare alone */
  def strips: ArraySeq[ViewCounts] = views.filter(view => view.kind == ViewKind.Display && !view.isShown)

  def mirrors: ArraySeq[ViewCounts] = views.filter(_.kind == ViewKind.Mirror)

  override def toString: String = (CountText.sentence(ArraySeq(s"${CountText.of(objects, "object")} in the scene", s"${CountText.of(hidden)} hidden")) +: views).mkString("\n")
}


object SceneCounts {
  given CanEqual[SceneCounts | Null, SceneCounts | Null] = CanEqual.derived
}
