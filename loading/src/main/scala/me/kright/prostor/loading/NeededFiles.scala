package me.kright.prostor.loading

import me.kright.prostor.importer.cache.FileStamp


import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** The files that something is read from, each as it was before it was looked at: one that is written in the midst of the reading has changed too. Any thread. */
private[prostor] final class NeededFiles {
  private val stamps = new ConcurrentHashMap[Path, Option[FileStamp]]()

  def add(file: Path): Unit = stamps.computeIfAbsent(file.toAbsolutePath.normalize, stampOf(_))

  /** whether one of them is another now, or is there at last; one that is gone may be on its way back */
  def haveChanged: Boolean = {
    val each = stamps.entrySet.iterator
    var isFound = false
    while (!isFound && each.hasNext) {
      val file = each.next()
      val now = stampOf(file.getKey)
      isFound = now.isDefined && now != file.getValue
    }
    isFound
  }

  private def stampOf(file: Path): Option[FileStamp] = try Some(FileStamp.of(file)) catch { case _: IOException => None }
}
