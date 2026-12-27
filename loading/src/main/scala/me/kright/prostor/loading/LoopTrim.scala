package me.kright.prostor.loading

import me.kright.prostor.importer.ModelCache

/** [[ModelCache.trim]] beside a loop; nobody waits for its end. */
private final class LoopTrim(cache: ModelCache) extends Runnable {
  /** to be read once it is ended */
  var said: String | Null = null
  @volatile var isEnded = false

  override def run(): Unit = {
    said = cache.trim()
    isEnded = true
  }
}
