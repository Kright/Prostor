package me.kright.prostor.loading

import me.kright.prostor.importer.ModelCache

import java.util.concurrent.{Executor, RejectedExecutionException}

/** Keeps a [[ModelCache]] within its bound while a loop goes on.
 *
 * @param tell takes what the cache has to say, by [[update]] */
private[loading] final class CacheTrims(cache: ModelCache, executor: Executor, tell: String => Unit) {
  private var trimming: BackgroundWork[String | Null] | Null = null

  /** once a frame, on the thread of the loop */
  def update(isQuiet: Boolean): Unit = {
    val now = trimming
    if (now != null && now.isEnded) {
      val told = now.result
      if (told != null) tell(told match {
        case why: Throwable => s"the cache of models could not be trimmed: $why"
        case said: String => s"$said, `cacheBytes` of ProstorApp"
      })
      trimming = null
    }
    if (trimming == null && cache.isTrimDue(isQuiet)) {
      val next = new BackgroundWork(() => cache.trim())
      trimming = next
      // one that takes no more work is of a program that ends
      try executor.execute(next) catch { case _: RejectedExecutionException => () }
    }
  }
}
