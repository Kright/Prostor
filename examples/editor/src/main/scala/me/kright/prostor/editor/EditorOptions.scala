package me.kright.prostor.editor

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** What stands after the name of the program.
 *
 * @param file     a model, to be looked at, or a scene, `….jsonl`, which may not be there yet; null for a new scene without a name
 * @param models   the folder of what Shift+A offers; null for that of the scene
 * @param isLaptop there is no middle button and no numpad
 * @param isRemote an agent may ask and build: the door of `prostor-remote` is open */
private[editor] final case class EditorOptions(file: Path | Null, models: Path | Null, isLaptop: Boolean, isRemote: Boolean = false) derives CanEqual


private[editor] object EditorOptions {
  val usage: String =
    """what is to be opened; without a word a new scene, and the menu File has the rest:
      |  car.glb                       a model, read again whenever it is written
      |  yard.jsonl [--models props]   a scene, a new one if there is no such file
      |  --laptop                      Alt and the left button is the middle one, digits are the numpad
      |  --remote                      an agent on this machine may look, and build in a scene; the menu Edit does it too""".stripMargin

  /** null if they make no sense */
  def of(options: ArraySeq[String]): EditorOptions | Null = {
    val (isLaptop, isRemote) = (options.contains("--laptop"), options.contains("--remote"))
    val rest = options.filter(option => option != "--laptop" && option != "--remote")
    val at = rest.indexOf("--models")
    val files = if (at < 0) rest else rest.take(at) ++ rest.drop(at + 2)
    val isKnown = files.size <= 1 && !files.exists(_.startsWith("--")) && (at < 0 || at + 1 < rest.size)
    if (!isKnown) null
    else EditorOptions(if (files.isEmpty) null else Path.of(files(0)), models = if (at < 0) null else Path.of(rest(at + 1)), isLaptop, isRemote)
  }
}
