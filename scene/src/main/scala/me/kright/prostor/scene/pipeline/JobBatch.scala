package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.given

import scala.collection.immutable.ArraySeq

/** what [[SideBySide]] was brought at once */
private[scene] final class JobBatch(jobs: ArraySeq[() => Unit]) {
  // under the lock
  private var next = 0
  private var running = 0
  private var isStopped = false
  private var failed = jobs.size
  private var failure: Throwable | Null = null

  /** some that nobody has begun */
  def hasMore: Boolean = synchronized(!isStopped && next < jobs.size)

  /** Does what nobody has begun, until there is none left.
   *
   * @param isInterruptible whether an interrupt of this thread is for the jobs */
  def work(isInterruptible: Boolean): Unit = {
    var index = begin(isInterruptible)
    while (index >= 0) {
      val why = try {
        jobs(index)()
        null
      } catch { case e: Throwable => e }
      end(index, why)
      index = begin(isInterruptible)
    }
  }

  /** no more are begun, for a reason that is of no job */
  def giveUp(why: Throwable): Unit = synchronized {
    isStopped = true
    failed = -1
    failure = why
  }

  /** After [[work]] or [[giveUp]], on the thread that an interrupt of the jobs comes to. What others are at is waited for, for they use what the caller closes. */
  def awaitEnd(): Unit = synchronized {
    var isInterrupted = Thread.interrupted()
    while (running > 0) {
      try wait() catch {
        case _: InterruptedException => isInterrupted = true
      }
    }
    if (isInterrupted) throw new InterruptedException
    val why = failure
    if (why != null) throw why
  }

  /** @return -1 when there is nothing to begin */
  private def begin(isInterruptible: Boolean): Int = synchronized {
    if (isInterruptible && Thread.currentThread.isInterrupted) isStopped = true
    if (!hasMore) -1
    else {
      running += 1
      next += 1
      next - 1
    }
  }

  private def end(index: Int, why: Throwable | Null): Unit = synchronized {
    running -= 1
    if (why != null) {
      isStopped = true
      if (index < failed) {
        failed = index
        failure = why
      }
    }
    notifyAll()
  }
}
