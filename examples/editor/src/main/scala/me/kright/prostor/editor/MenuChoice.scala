package me.kright.prostor.editor

/** @param hint       beside the name: its size, a key for it
 *  @param heading    over the first of those that have it; empty for none
 *  @param otherNames by which it is found too, not shown
 *  @param isNow      it is the one that holds now */
private[editor] final class MenuChoice(val name: String, val hint: String, val heading: String, val otherNames: String, val isNow: Boolean)(val run: () => Unit)


private[editor] object MenuChoice {
  def apply(name: String, hint: String = "", heading: String = "", otherNames: String = "", isNow: Boolean = false)(run: => Unit): MenuChoice =
    new MenuChoice(name, hint, heading, otherNames, isNow)(() => run)
}
