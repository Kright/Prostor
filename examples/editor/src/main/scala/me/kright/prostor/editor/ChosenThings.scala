package me.kright.prostor.editor

import me.kright.prostor.scenefile.Layout

import scala.collection.immutable.ArraySeq

/** The names of what is chosen, in the order it was. */
private[editor] final class ChosenThings {
  private var chosen = ArraySeq.empty[String]

  def names: ArraySeq[String] = chosen

  def isEmpty: Boolean = chosen.isEmpty

  def contains(name: String): Boolean = chosen.contains(name)

  /** the one whose numbers are shown, that of the last click; null for none */
  def active: String | Null = chosen.lastOption.orNull

  def isActive(name: String): Boolean = chosen.lastOption.contains(name)

  def choose(names: ArraySeq[String]): Unit = chosen = names.distinct

  def add(names: ArraySeq[String]): Unit = chosen = chosen.filterNot(names.contains) ++ names.distinct

  def remove(names: ArraySeq[String]): Unit = chosen = chosen.filterNot(names.contains)

  /** as a click with Shift in Blender: it is the active one now, and one that was so is not chosen any more */
  def turn(name: String): Unit = if (isActive(name)) remove(ArraySeq(name)) else add(ArraySeq(name))

  /** what is no more there is not chosen */
  def follow(layout: Layout): Unit = if (!chosen.forall(layout.things.contains)) chosen = chosen.filter(layout.things.contains)

  /** for the name of a step: "post-k3f9", "3 things" */
  override def toString: String = if (chosen.size == 1) chosen(0) else s"${chosen.size} things"
}
