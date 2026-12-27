package me.kright.prostor.importer.cache

import java.nio.file.{AccessDeniedException, Files, Path, StandardCopyOption}
import java.util.UUID
import java.util.concurrent.locks.LockSupport

/** Makes the folder of `target` if there is none, writes a file beside it and renames that: nobody sees a half, and of several who write at once the last one wins. */
private[importer] object WrittenBeside {
  private inline val patienceNs = 1_000_000_000L

  def apply(target: Path)(write: Path => Unit): Unit = {
    val written = target.resolveSibling(s"${target.getFileName}.${UUID.randomUUID}.tmp")
    Files.createDirectories(target.getParent)
    try {
      write(written)
      val until = System.nanoTime() + patienceNs
      while (!isMoved(written, target, isLast = System.nanoTime() > until || Thread.currentThread().isInterrupted)) LockSupport.parkNanos(1_000_000L)
    } finally {
      Files.deleteIfExists(written)
    }
  }

  /** Windows replaces no file that somebody reads just now */
  private def isMoved(written: Path, target: Path, isLast: Boolean): Boolean = try {
    Files.move(written, target, StandardCopyOption.ATOMIC_MOVE)
    true
  } catch {
    case _: AccessDeniedException if !isLast && Files.exists(target) => false
  }
}
