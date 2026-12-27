package me.kright.prostor.importer.cache

import java.nio.file.Path

private final case class CacheEntry(file: Path, kind: CacheKind, bytes: Long, modifiedMs: Long) {
  /** those with the least go first */
  def agedMs: Long = modifiedMs - kind.goesEarlierMs
}
