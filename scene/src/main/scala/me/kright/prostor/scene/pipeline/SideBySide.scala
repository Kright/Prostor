package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.given

import java.util.concurrent.{Executor, RejectedExecutionException}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Jobs that wait for nobody, done by the thread that brings them and by those that an executor has free, so an executor of one thread, or one that is busy, is
 * enough. A job may bring others. Any thread.
 *
 * @param mostHelpers of the executor at once, for all that is brought here */
private[scene] final class SideBySide(executor: Executor, mostHelpers: Int) {
  // under the lock
  private var helpers = 0
  private val batches = ArrayBuffer[JobBatch]()

  /** Returns when all are done. If some fail no more are begun, and when those that were begun have ended the error of the first in the order of `jobs` is
   * thrown, the one that doing them one after another would throw. So does an interrupt of this thread. */
  def run(jobs: ArraySeq[() => Unit]): Unit = {
    val batch = new JobBatch(jobs)
    synchronized(batches += batch)
    try {
      var called = 1
      while (called < jobs.size && callHelper()) called += 1
      batch.work(isInterruptible = true)
    } catch {
      case e: Throwable => batch.giveUp(e)
    } finally synchronized(batches -= batch)
    batch.awaitEnd()
  }

  private def callHelper(): Boolean = {
    val isFree = synchronized {
      val isFree = helpers < mostHelpers
      if (isFree) helpers += 1
      isFree
    }
    isFree && (try {
      executor.execute(() => help())
      true
    } catch {
      case e: Throwable =>
        synchronized(helpers -= 1)
        if (e.isInstanceOf[RejectedExecutionException]) false else throw e
    })
  }

  private def help(): Unit = {
    var batch = begunLast()
    while (batch != null) {
      batch.work(isInterruptible = false)
      batch = begunLast()
    }
  }

  /** For what was begun before waits for it. The helper leaves with null: whoever brings a batch after that calls another. */
  private def begunLast(): JobBatch | Null = synchronized {
    var i = batches.length - 1
    while (i >= 0 && !batches(i).hasMore) i -= 1
    if (i >= 0) batches(i)
    else {
      helpers -= 1
      null
    }
  }
}


private[scene] object SideBySide {
  /** frames and models have the rest of the processor */
  def of(executor: Executor): SideBySide = new SideBySide(executor, mostHelpers = Math.clamp(Runtime.getRuntime.availableProcessors / 4, 1, mostOfUse))

  /** More are of no use that shows: 12 programs that the driver of NVIDIA has never seen take 16 s without help, 5.7 with one, 4.6 with two, 3.7 with five, 4.1 with
   * eight; medians of four on a processor busy with others. */
  private val mostOfUse = 4
}
