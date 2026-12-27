package me.kright.prostor.editor

import java.io.IOException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, InvalidPathException, Path}
import scala.collection.immutable.ArraySeq

/** The scenes and models that were open last, the newest first: a path a line in a small file that all editors of this user share. What is wrong with that file is as if it were not there.
 *
 * @param file null: they are known until the end of the program alone */
private[editor] final class RecentFiles(file: Path | Null) {
  private var known = read(or = ArraySeq.empty)

  /** those whose files are there now; one on a drive that is away comes back with it */
  def there: ArraySeq[Path] = known.filter(Files.isRegularFile(_))

  /** @param opened whole and normal */
  def add(opened: Path): Unit = {
    // another editor may have opened some since
    val before = read(or = known)
    known = (opened +: before.filterNot(_.equals(opened))).take(RecentFiles.most)
    if (file != null && !known.map(_.toString).sameElements(before.map(_.toString))) {
      try {
        Files.createDirectories(file.getParent)
        Files.writeString(file, known.mkString("", "\n", "\n"))
      } catch { case _: IOException => () }
    }
  }

  private def read(or: ArraySeq[Path]): ArraySeq[Path] =
    if (file == null) or
    else try ArraySeq.from(new String(Files.readAllBytes(file), UTF_8).linesIterator.flatMap(RecentFiles.pathOf)).distinct.take(RecentFiles.most)
    catch { case _: IOException => or }
}


private object RecentFiles {
  private inline val most = 12

  private def pathOf(line: String): Option[Path] =
    try Option.when(Path.of(line).isAbsolute)(Path.of(line).normalize) catch { case _: InvalidPathException => None }
}
