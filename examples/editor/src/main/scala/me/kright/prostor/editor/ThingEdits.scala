package me.kright.prostor.editor

import me.kright.prostor.scenefile.{Layout, LayoutThing}

import scala.collection.immutable.ArraySeq

/** What commands do to all that is chosen, each time one step of undo. They are asked for only when there is something to be done, as the table of [[SceneDesk]] says. */
private[editor] final class ThingEdits(scene: EditedScene, chosen: ChosenThings, states: ThingStates, tell: String => Unit) {
  def chooseAll(): Unit = chosen.choose(ArraySeq.from(scene.layout.things.keysIterator).filter(states.isFree))

  def delete(): Unit = {
    val step = s"delete $chosen"
    scene.put(chosen.names.foldLeft(scene.layout)(_.withoutThing(_)), step)
    tell(s"$step; Ctrl+Z gives back")
  }

  /** @param step   its name, "turn"
   *  @param change of each */
  def change(step: String)(change: LayoutThing => LayoutThing): Unit =
    scene.put(chosen.names.foldLeft(scene.layout)((layout, name) => layout.withThing(change(layout.thing(name)))), s"$step $chosen")

  /** of the last one that is chosen
   *
   * @param name of no other thing */
  def rename(name: String): Unit = {
    val before = scene.layout.thing(chosen.active.nn)
    scene.put(scene.layout.withoutThing(before.name).withThing(before.copy(name = name)), s"name ${before.name} $name")
    chosen.add(ArraySeq(name))
  }

  def chooseGroups(): Unit = {
    val groups = chosen.names.flatMap(name => Option(scene.layout.thing(name).group)).distinct
    if (groups.isEmpty) tell(s"$chosen: of no group, M gives one")
    else chosen.add(ArraySeq.from(scene.layout.things.valuesIterator).filter(thing => groups.contains(String.valueOf(thing.group)) && states.isFree(thing.name)).map(_.name))
  }

  /** The copies are chosen and in no step yet: seen, where the others stand.
   *
   * @return the scene with them */
  def copy(): Layout = {
    val names = ArraySeq.newBuilder[String]
    val next = chosen.names.foldLeft(scene.layout) { (layout, name) =>
      val copy = layout.newNameLike(name)
      names += copy
      layout.withThing(layout.thing(name).copy(name = copy))
    }
    scene.preview(next)
    chosen.choose(names.result())
    next
  }

  /** what is hidden is not chosen any more, as in Blender */
  def hide(): Unit = {
    chosen.names.foreach(states.hide(_))
    tell(s"$chosen hidden, for the eye alone: the file and a game do not know of it. Alt+H shows all")
    chosen.choose(ArraySeq.empty)
  }

  /** what is locked stays: the ground */
  def hideOthers(): Unit = {
    val others = ArraySeq.from(scene.layout.things.keysIterator).filter(name => states.isFree(name) && !chosen.contains(name))
    others.foreach(states.hide(_))
    tell(s"${others.size} others hidden, Alt+H shows all")
  }

  def showAll(): Unit = chosen.choose(states.showAll())

  def lock(): Unit = {
    chosen.names.foreach(states.lock(_))
    tell(s"$chosen locked: no click takes it. Alt+L unlocks all")
    chosen.choose(ArraySeq.empty)
  }

  def unlockAll(): Unit = tell(s"${states.unlockAll().mkString(", ")} unlocked")

  def undo(): Unit = tell(s"undone: ${scene.undo()}")

  def redo(): Unit = tell(s"done again: ${scene.redo()}")
}
