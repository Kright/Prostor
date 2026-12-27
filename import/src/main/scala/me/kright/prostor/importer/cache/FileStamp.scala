package me.kright.prostor.importer.cache

import java.nio.file.attribute.{BasicFileAttributes, FileTime}
import java.nio.file.{Files, Path}
import java.util.concurrent.TimeUnit

/** What the system tells of a file that nobody has to read: while it stays the bytes do.
 *
 * @param changedNs of the bytes or of anything else, which no copy and no `touch` sets back; on Windows, which does not tell it, when the file was made */
final case class FileStamp(bytes: Long, modifiedNs: Long, changedNs: Long) derives PackedCodec, CanEqual {
  /** Clocks of file systems go by steps, on FAT of 2 s: a file that was changed just now may be changed again and keep its times. */
  def isOlderThan(timeMs: Long): Boolean = Math.max(modifiedNs, changedNs) < TimeUnit.MILLISECONDS.toNanos(timeMs - 2000)
}

object FileStamp {
  def of(file: Path): FileStamp = {
    val attributes = Files.readAttributes(file, classOf[BasicFileAttributes])
    val changed = if (file.getFileSystem.supportedFileAttributeViews.contains("unix")) Files.getAttribute(file, "unix:ctime").asInstanceOf[FileTime] else attributes.creationTime
    FileStamp(attributes.size, attributes.lastModifiedTime.to(TimeUnit.NANOSECONDS), changed.to(TimeUnit.NANOSECONDS))
  }
}
