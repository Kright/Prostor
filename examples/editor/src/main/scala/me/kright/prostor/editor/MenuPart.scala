package me.kright.prostor.editor

import scala.collection.immutable.ArraySeq

/** Rows of the [[KeyTable]] that stand together: between two lines of a menu, or behind a line of it.
 *
 * @param name of that line, empty for none
 * @param draw fields of ImGui over the rows, which only the menu has; null for none */
private[editor] final class MenuPart(val menu: EditorMenu, val name: String, val rows: ArraySeq[KeyRow], val draw: (() => Unit) | Null)


private[editor] object MenuPart {
  def apply(menu: EditorMenu, name: String = "")(rows: KeyRow*): MenuPart = new MenuPart(menu, name, ArraySeq.from(rows), draw = null)

  def ofFields(menu: EditorMenu)(draw: => Unit)(rows: KeyRow*): MenuPart = new MenuPart(menu, "", ArraySeq.from(rows), () => draw)
}
