package me.kright.prostor.importer.cache

import java.io.IOException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.{BasicFileAttributes, FileTime}
import java.nio.file.{DirectoryIteratorException, Files, Path}
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** Keeps the files of a [[ModelCache]] within a number of bytes: those used longest ago go, but none that was used through this object.
 *
 * When a file was used stands in its time of modification, written at most once a day: systems do not keep the time of access. So a model counts a day
 * older than it is, and never outlives one of its images. Any thread. */
private[importer] final class CacheFiles(folder: Path, maxBytes: Long) {
  require(maxBytes > 0, s"a cache of $maxBytes bytes")
  private val step = maxBytes / 16
  private val used = mutable.HashSet[Path]()
  private var usedBytes = 0L
  private var usedAtTrim = -1L
  private var isTold = false

  /** To be called before the file is read, or when it is written: from here on it stays. */
  def use(file: Path): Unit = synchronized {
    try {
      val attributes = Files.readAttributes(file, classOf[BasicFileAttributes])
      if (used.add(file)) usedBytes += attributes.size
      val now = System.currentTimeMillis
      if (Math.abs(now - attributes.lastModifiedTime.toMillis) > CacheFiles.dayMs) Files.setLastModifiedTime(file, FileTime.fromMillis(now))
    } catch {
      case _: IOException => ()
    }
  }

  /** @param isQuiet whether nobody waits for a model: the first time is put off until then */
  def isTrimDue(isQuiet: Boolean): Boolean = synchronized {
    (isQuiet && usedAtTrim < 0) || usedBytes - Math.max(usedAtTrim, 0) >= Math.max(step, 1)
  }

  /** @return what is to be told, once: that the bound is less than what is used */
  def trim(): String | Null = {
    synchronized { usedAtTrim = usedBytes }
    val kept = CacheKind.values.flatMap(kind => list(kind)).sortBy(_.agedMs)
    var bytes = kept.map(_.bytes).sum
    // some room, or the next image would call for the next trim
    val enough = if (bytes > maxBytes) maxBytes - step else maxBytes
    var i = 0
    while (bytes > enough && i < kept.length) {
      if (leaves(kept(i))) bytes -= kept(i).bytes
      i += 1
    }
    synchronized {
      if (usedBytes <= maxBytes || isTold) null
      else {
        isTold = true
        s"this run has used ${CacheFiles.gigabytes(usedBytes)} of prepared models in '$folder', and the bound of that cache is ${CacheFiles.gigabytes(maxBytes)}: " +
          "what does not fit is prepared anew by later runs. Give the cache a larger `maxBytes`"
      }
    }
  }

  /** @return whether it counts no more: it is gone, or was never a file of the cache */
  private def leaves(entry: CacheEntry): Boolean = try {
    if (!entry.kind.isOwn(entry.file)) true
    else synchronized {
      // another program may have used it since it was listed
      if (used.contains(entry.file) || Files.getLastModifiedTime(entry.file).toMillis != entry.modifiedMs) false
      else {
        Files.deleteIfExists(entry.file)
        if (entry.kind == CacheKind.Model) deleteStamps(entry.file)
        true
      }
    }
  } catch {
    // a program of Windows may hold it so that it cannot be deleted
    case _: IOException => !Files.exists(entry.file)
  }

  private def deleteStamps(model: Path): Unit = {
    val stamps = ModelSources.stampsOf(model)
    if (Files.isRegularFile(stamps, NOFOLLOW_LINKS) && CacheKind.startsWith(Using.resource(Files.newInputStream(stamps))(_.readNBytes(8)), ModelSources.signature)) {
      Files.deleteIfExists(stamps)
    }
  }

  /** without what is no file or of others by its name; what was left unfinished a day ago is deleted at once */
  private def list(kind: CacheKind): ArrayBuffer[CacheEntry] = {
    val entries = ArrayBuffer[CacheEntry]()
    val now = System.currentTimeMillis
    try Using.resource(Files.newDirectoryStream(folder.resolve(kind.folder))) { files =>
      files.forEach { file =>
        val name = file.getFileName.toString
        if (kind.isNamed(name) || kind.isUnfinished(name)) try {
          val attributes = Files.readAttributes(file, classOf[BasicFileAttributes], NOFOLLOW_LINKS)
          val modifiedMs = attributes.lastModifiedTime.toMillis
          if (attributes.isRegularFile) {
            if (kind.isNamed(name)) entries += CacheEntry(file, kind, attributes.size, modifiedMs)
            else if (now - modifiedMs > CacheFiles.dayMs) Files.deleteIfExists(file)
          }
        } catch {
          case _: IOException => ()
        }
      }
    } catch {
      case _: IOException | _: DirectoryIteratorException => ()
    }
    entries
  }
}


private[importer] object CacheFiles {
  inline val dayMs = 24 * 3600 * 1000L

  private def gigabytes(bytes: Long): String = String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1e9)
}
