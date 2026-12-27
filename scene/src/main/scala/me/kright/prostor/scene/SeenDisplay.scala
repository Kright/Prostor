package me.kright.prostor.scene

import me.kright.prostor.view.{ViewGroup, Viewpoint}

import scala.collection.immutable.ArraySeq

/** What a group of a [[Viewpoint]] is to a player, for the answers of [[Scene.count]] and [[Scene.explain]].
 *
 * @param group the part of the group that is shown, its pixels counted as the program counts them; null if none is: it is drawn for the glare */
final case class SeenDisplay(name: String, group: ViewGroup | Null) derives CanEqual


object SeenDisplay {
  /** every group is a display, and is shown whole */
  def of(viewpoint: Viewpoint): ArraySeq[SeenDisplay] = viewpoint.groups.zipWithIndex.map((group, i) => SeenDisplay(s"display ${i + 1}", group))
}
