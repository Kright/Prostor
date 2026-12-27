package me.kright.prostor.scenefile

import java.io.IOException
import java.nio.channels.ClosedByInterruptException
import java.nio.file.{Files, Path}
import scala.collection.mutable.ArrayBuffer

/** Files and folders that were made here, to be taken away again. */
private final class MadeFiles {
  private val made = ArrayBuffer[Path]()

  /** with those around it that are not there */
  def makeFolder(path: Path): Unit = if (!Files.isDirectory(path)) {
    val around = path.getParent
    if (around != null) makeFolder(around)
    Files.createDirectory(path)
    made += path
  }

  /** it is about to be made */
  def add(file: Path): Unit = made += file

  /** a folder into which somebody else has put something stays */
  def takeAway(): Unit = made.reverseIterator.foreach { path =>
    try Files.deleteIfExists(path) catch { case _: IOException => () }
  }
}


private object MadeFiles {
  /** what the disk says has often no name of the file in it
   *
   * @param what could not be done, "copied" */
  def naming[T](file: Path, what: String)(work: => T): T = try work catch {
    case e: ClosedByInterruptException => throw e
    case e: IOException => throw new IOException(s"$file cannot be $what: $e", e)
  }
}
