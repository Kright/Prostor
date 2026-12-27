package me.kright.prostor.editor

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.model.SolidShape

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** What is hidden and what is locked. It is for the eye and the hand of who edits: the file of the scene has nothing of it, so a game shows all. */
private[editor] final class ThingStates(app: ProstorApp, scene: EditedScene) {
  private val hidden = mutable.LinkedHashSet[String]()
  private val locked = mutable.LinkedHashSet[String]()
  /** out of sight while a few are looked at alone, hidden or not */
  private var aside = Set.empty[String]

  def isHidden(name: String): Boolean = hidden.contains(name) || aside.contains(name)

  /** seen and never chosen by the mouse */
  def isLocked(name: String): Boolean = locked.contains(name)

  def isFree(name: String): Boolean = !isHidden(name) && !isLocked(name)

  def hide(name: String, isHidden: Boolean = true): Unit = {
    if (isHidden) hidden += name else hidden -= name
    show(name)
  }

  /** All others are out of sight, the ground too. What was hidden before stays so after [[together]]. */
  def leaveAlone(names: ArraySeq[String]): Unit = {
    aside = scene.standing.layout.things.keySet.toSet -- names
    aside.foreach(show)
  }

  def together(): Unit = {
    val names = aside
    aside = Set.empty
    names.foreach(show)
  }

  /** @return those of the scene that were hidden */
  def showAll(): ArraySeq[String] = {
    val names = ArraySeq.from(hiddenNames)
    ArraySeq.from(hidden).foreach(hide(_, isHidden = false))
    names
  }

  def lock(name: String, isLocked: Boolean = true): Unit = if (isLocked) locked += name else locked -= name

  def unlockAll(): ArraySeq[String] = {
    val names = ArraySeq.from(lockedNames)
    locked.clear()
    names
  }

  /** What is so long and flat is what all stands on, a lawn or a way: clicks, rectangles and the first view are for what is on it. */
  def lockGround(): ArraySeq[String] = {
    val ground = ArraySeq.from(scene.layout.things.valuesIterator).filter { thing =>
      val shape = thing.shape
      shape != null && shape.kind == SolidShape.Box && Math.max(shape.size.x, shape.size.z) >= ThingStates.leastGround && shape.size.y <= ThingStates.mostHeight
    }.map(_.name)
    ground.foreach(lock(_))
    ground
  }

  /** after another layout is shown: a thing that has come back by undo is a new node */
  def renew(): Unit = {
    hidden.foreach(show)
    aside.foreach(show)
  }

  def hiddenNames: Iterable[String] = hidden.view.filter(scene.standing.layout.things.contains)

  def lockedNames: Iterable[String] = locked.view.filter(scene.standing.layout.things.contains)

  private def show(name: String): Unit =
    if (scene.standing.layout.things.contains(name)) app.scene.show(scene.standing.node(name), !isHidden(name))
}


private object ThingStates {
  /** metres */
  private inline val leastGround = 20.0
  private inline val mostHeight = 0.5
}
