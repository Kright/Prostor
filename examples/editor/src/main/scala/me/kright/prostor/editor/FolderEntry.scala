package me.kright.prostor.editor

import java.io.IOException
import java.nio.file.attribute.FileTime
import java.nio.file.{Files, Path}
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import scala.collection.immutable.ArraySeq
import scala.jdk.StreamConverters.*
import scala.util.Using

/** A line of the [[FileWindow]].
 *
 * @param time when it was written, for people; empty for a folder */
private[editor] final class FolderEntry(val path: Path, val isFolder: Boolean, val time: String) {
  val name: String = FileNames.nameOf(path)
}


private[editor] object FolderEntry {
  private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").nn.withZone(ZoneId.systemDefault)

  /** Folders, then the files that are wanted, by name; without those that begin with a dot.
   *
   * @throws IOException if the folder cannot be read */
  def of(folder: Path, isWanted: Path => Boolean): ArraySeq[FolderEntry] = {
    val seen = Using.resource(Files.list(folder))(_.toScala(ArraySeq)).filterNot(FileNames.nameOf(_).startsWith("."))
    val (folders, files) = seen.sortBy(FileNames.nameOf(_).toLowerCase).partition(Files.isDirectory(_))
    folders.map(new FolderEntry(_, isFolder = true, time = "")) ++ files.filter(isWanted).map(file => new FolderEntry(file, isFolder = false, timeOf(file)))
  }

  private def timeOf(file: Path): String = try format.format(Files.getLastModifiedTime(file).toInstant).nn catch { case _: IOException => "" }
}
