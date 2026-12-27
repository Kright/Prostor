package me.kright.prostor.model

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.Path

/** How a reader comes to its files, so that who keeps its model knows of them: by [[read]], or by calls of the two functions around a reading of its own. Any thread.
 *
 * @param needs  hears of a file before it is opened, be it there or not
 * @param opened hears of its bytes, all of them */
final class ModelFiles(val needs: Path => Unit = _ => (), val opened: (Path, MemorySegment) => Unit = (_, _) => ()) {
  def read(file: Path)(using Arena): MemorySegment = {
    needs(file)
    val bytes = FileMemory.read(file)
    opened(file, bytes)
    bytes
  }
}
