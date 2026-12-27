package me.kright.prostor.editor

import me.kright.prostor.engine.FrameInput

import scala.collection.immutable.ArraySeq

/** All commands and keys of the editor, once: the keys, the menus of the bar, the search and the help are made of it.
 *
 * @param unsorted those of one menu are in their order, whatever stands between them
 * @param absent   keys of Blender for what is not here: each with a sentence that says where it is */
private[editor] final class KeyTable(unsorted: ArraySeq[MenuPart], absent: ArraySeq[(KeyChord, String)], tell: String => Unit) {
  /** menu by menu */
  val parts: ArraySeq[MenuPart] = unsorted.sortBy(_.menu.ordinal)
  val rows: ArraySeq[KeyRow] = parts.flatMap(_.rows)
  val commands: ArraySeq[EditorCommand] = commandsOf(parts)
  requireOnce()

  /** runs what was pressed */
  def answer(input: FrameInput): Unit = {
    val pressed = commands.find(_.chords.exists(_.wasPressed(input)))
    pressed.foreach(run)
    if (pressed.isEmpty) absent.find(_._1.wasPressed(input)).foreach((chord, why) => tell(s"$chord: $why"))
  }

  /** or tells why not */
  def run(command: EditorCommand): Unit = {
    val why = command.refusal()
    if (why == null) command.run() else tell(why)
  }

  /** for the search, under the names of their menus */
  def choices: ArraySeq[MenuChoice] = parts.flatMap(part => commandsOf(ArraySeq(part)).map { command =>
    MenuChoice(command.name, command.keys, heading = part.menu.toString, otherNames = s"${part.menu} ${part.name}")(run(command))
  })

  private def commandsOf(parts: ArraySeq[MenuPart]): ArraySeq[EditorCommand] = parts.flatMap(_.rows).collect { case command: EditorCommand => command }

  private def requireOnce(): Unit = {
    val all = commands.flatMap(_.chords) ++ absent.map(_._1)
    val twice = all.diff(all.distinct)
    require(twice.isEmpty, s"keys with two meanings: ${twice.mkString(", ")}")
  }
}
