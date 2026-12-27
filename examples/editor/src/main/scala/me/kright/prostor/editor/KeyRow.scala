package me.kright.prostor.editor

import scala.collection.immutable.ArraySeq

/** A row of the [[KeyTable]]. */
private[editor] sealed trait KeyRow {
  /** as a person reads them; empty for a command without any */
  def keys: String

  def name: String
}


/** What a brick of the engine reads by itself and no menu can do: a drag, a key during a motion. */
private[editor] final class EngineKeys(val keys: String, val name: String) extends KeyRow


/** What the editor does by a key, by a line of a menu and out of the search, F3.
 *
 * @param chords  any of them
 * @param ofBrick the key by which a brick of the engine does the same by itself, empty for none
 * @param run     only if there is no `refusal`: `KeyTable.run`
 * @param refusal why it cannot be done now, null if it can
 * @param isOn    of what is there or not, a tick in the menu; null for what is no state
 * @param detail  behind the name in the menu, what undo takes back; null for nothing
 * @param choices of what is one of several: the menu shows them at once, and `run` asks for one; null for others */
private[editor] final case class EditorCommand(name: String, chords: ArraySeq[KeyChord], ofBrick: String, run: () => Unit, refusal: () => String | Null = () => null,
                               isOn: (() => Boolean) | Null = null, detail: () => String | Null = () => null, choices: (() => ArraySeq[MenuChoice]) | Null = null) extends KeyRow {
  override def keys: String = if (chords.isEmpty) ofBrick else chords.mkString(", ")

  def unless(why: => String | Null): EditorCommand = copy(refusal = () => why)

  def ticked(isOn: => Boolean): EditorCommand = copy(isOn = () => isOn)

  def detailed(detail: => String | Null): EditorCommand = copy(detail = () => detail)
}


private[editor] object EditorCommand {
  def apply(name: String, chords: KeyChord*)(run: => Unit): EditorCommand = EditorCommand(name, ArraySeq.from(chords), ofBrick = "", () => run)

  /** @param key that a brick of the engine reads */
  def ofBrick(name: String, key: String)(run: => Unit): EditorCommand = new EditorCommand(name, ArraySeq.empty[KeyChord], key, () => run)

  /** @param question over the list that the key opens */
  def oneOf(name: String, question: String, menu: ChoiceMenu, chords: KeyChord*)(choices: => ArraySeq[MenuChoice]): EditorCommand =
    EditorCommand(name, ArraySeq.from(chords), ofBrick = "", () => menu.open(question, choices), choices = () => choices)
}
