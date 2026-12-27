package me.kright.prostor.engine

import me.kright.prostor.vulkan.VulkanPipelineCache

import java.util.concurrent.{Executor, RejectedExecutionException}

/** Has the pipelines of a run written beside its loop, for a game may be killed at any moment: when none was made for a while, and now and then while they still come. */
private[engine] final class PipelineSaves(cache: VulkanPipelineCache, executor: Executor, tell: String => Unit) {
  private var seen = 0
  private var lastMadeNs = 0L
  private var lastSavedNs = System.nanoTime()
  @volatile private var isSaving = false
  private var told: String | Null = null

  /** once a frame */
  def update(): Unit = if (cache.file != null) {
    val (now, unsaved) = (System.nanoTime(), cache.unsaved)
    if (unsaved != seen) {
      seen = unsaved
      lastMadeNs = now
    }
    if (unsaved > 0 && !isSaving && (now - lastMadeNs > PipelineSaves.quietNs || now - lastSavedNs > PipelineSaves.longNs)) {
      lastSavedNs = now
      isSaving = true
      try executor.execute(() => try cache.save() finally isSaving = false) catch {
        case _: RejectedExecutionException => isSaving = false
      }
    }
    val trouble = cache.trouble
    if (trouble != null && !trouble.equals(told)) {
      told = trouble
      tell(trouble)
    }
  }
}


private object PipelineSaves {
  private inline val quietNs = 2_000_000_000L
  private inline val longNs = 15_000_000_000L
}
