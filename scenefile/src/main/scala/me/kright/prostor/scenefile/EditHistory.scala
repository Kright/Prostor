package me.kright.prostor.scenefile

import java.nio.file.Path
import scala.collection.mutable.ArrayBuffer

/** Undo and redo: a list of values, of which nothing has to know how to undo itself. For a program: `yard.show(history.undo())`. */
final class EditHistory private(steps: ArrayBuffer[(name: String, layout: Layout)], private var at: Int) {
  def this(start: Layout) = this(ArrayBuffer((name = "", layout = start)), at = 0)

  def layout: Layout = steps(at).layout

  /** What was undone is forgotten; the layout that is there already is no step.
   *
   * @param name for a menu, "move post" */
  def put(next: Layout, name: String): Unit = if (next ne layout) {
    steps.dropRightInPlace(steps.length - at - 1)
    steps += ((name = name, layout = next))
    at += 1
  }

  /** the layout of now; at the start it stays */
  def undo(): Layout = {
    if (at > 0) at -= 1
    layout
  }

  def redo(): Layout = {
    if (at < steps.length - 1) at += 1
    layout
  }

  /** The same steps for a file in another folder, each by [[Layout.inFolder]]: what is undone there is of that file too. */
  def inFolder(folder: Path): EditHistory = new EditHistory(steps.map(step => (name = step.name, layout = step.layout.inFolder(folder))), at)

  /** the name of the step that [[undo]] would take back, null for none */
  def undone: String | Null = if (at > 0) steps(at).name else null

  def redone: String | Null = if (at < steps.length - 1) steps(at + 1).name else null
}
