package me.kright.prostor.importer

import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{Executor, RejectedExecutionException}
import scala.collection.immutable.ArraySeq

/**
 * A stack of jobs, done by the thread that calls `run` and by the threads of an executor, as many as it gives and whenever it does.
 *
 * A job may push others and never waits for them. What is pushed last is begun first: work that is begun ends before more is taken up.
 */
private final class ImportJobs(executor: Executor) {
  private val maxHelpers = Runtime.getRuntime.availableProcessors - 1
  private val stack = ArrayDeque[() => Unit]()
  private var running = 0
  private var helpers = 0
  private var failure: Throwable | Null = null

  def push(job: () => Unit): Unit = synchronized {
    if (failure == null) {
      stack.push(job)
      notifyAll()
    }
  }

  /** @param last follows the last of `parts` to end, on its thread; not if one of them fails */
  def push(parts: ArraySeq[() => Unit], last: () => Unit): Unit =
    if (parts.isEmpty) {
      last()
    } else {
      val left = AtomicInteger(parts.size)
      parts.foreach { part =>
        push { () =>
          part()
          if (left.decrementAndGet() == 0) last()
        }
      }
    }

  /**
   * Returns when all jobs are done. After a failure of one, or an interrupt of this thread, no more are begun; it is thrown when those already
   * begun have ended.
   */
  def run(): Unit = {
    while (hasMore()) work()
    val problem = failure
    if (problem != null) throw problem
  }

  private def hasMore(): Boolean = synchronized {
    if (Thread.interrupted()) stop(InterruptedException())
    while (stack.isEmpty && running > 0) {
      try {
        wait()
      } catch {
        case interrupt: InterruptedException => stop(interrupt)
      }
    }
    !stack.isEmpty
  }

  /** An interrupt takes the place of a failure: whoever interrupts this thread waits for it. */
  private def stop(problem: Throwable): Unit = synchronized {
    stack.clear()
    if (failure == null || problem.isInstanceOf[InterruptedException]) failure = problem
  }

  private def work(): Unit = {
    callHelpers()
    var job = take()
    while (job != null) {
      try {
        job()
      } catch {
        case problem: Throwable => stop(problem)
      }
      ended()
      callHelpers()
      job = take()
    }
  }

  private def take(): (() => Unit) | Null = synchronized {
    if (stack.isEmpty || Thread.currentThread.isInterrupted) {
      null
    } else {
      running += 1
      stack.pop()
    }
  }

  private def ended(): Unit = synchronized {
    running -= 1
    notifyAll()
  }

  /** Between jobs only: an executor that runs a helper here and now would hold the memory of a job for the time of all others. */
  private def callHelpers(): Unit =
    try {
      while (wantsHelper()) executor.execute(() => help())
    } catch {
      case _: RejectedExecutionException => helperLeft()
      case problem: Throwable =>
        helperLeft()
        stop(problem)
    }

  private def wantsHelper(): Boolean = synchronized {
    val wants = helpers < Math.min(stack.size - 1, maxHelpers)
    if (wants) helpers += 1
    wants
  }

  private def help(): Unit = {
    work()
    helperLeft()
  }

  private def helperLeft(): Unit = synchronized {
    helpers -= 1
  }
}
