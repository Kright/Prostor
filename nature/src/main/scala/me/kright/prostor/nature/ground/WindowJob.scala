package me.kright.prostor.nature.ground

import me.kright.gametools.util.withLock

import java.util.concurrent.Executor
import java.util.concurrent.locks.ReentrantLock

/** Moves the windows beside the loop, all that have to at once, the coarse ones first. One job, begun again and again by the thread of the loop. */
private[nature] final class WindowJob(levels: Array[WindowLevel]) extends Runnable {
  private val lock = new ReentrantLock
  private val ended = lock.newCondition()
  /** written under the lock, read by the loop without it */
  @volatile private var isRunning = false
  @volatile private var isStopped = false
  private var failure: Throwable | Null = null
  /** where each window is to go; for the loop until [[begin]], then for the job */
  val columns, rows: Array[Int] = new Array[Int](levels.length)
  val isMoving: Array[Boolean] = new Array[Boolean](levels.length)
  /** of the levels that are coarser than this one the job is done with all */
  @volatile private var undone = 0

  /** @return whether the last one has ended; what went wrong in it is thrown here */
  def isIdle: Boolean = !isRunning && {
    if (failure != null) throw new IllegalStateException("the windows of the ground", failure)
    true
  }

  /** what [[begin]] was told of this level is on the card from the next frame on */
  def isDone(level: Int): Boolean = level >= undone

  /** after [[columns]], [[rows]] and [[isMoving]] were set */
  def begin(executor: Executor): Unit = {
    undone = levels.length
    isRunning = true
    try executor.execute(this) catch {
      case e: Throwable =>
        end(e)
        throw e
    }
  }

  override def run(): Unit = end(try {
    var i = levels.length - 1
    while (i >= 0 && !isStopped) {
      if (isMoving(i)) levels(i).moveTo(columns(i), rows(i), levels(Math.min(i + 2, levels.length - 1)))
      undone = i
      i -= 1
    }
    null
  } catch { case e: Throwable => e })

  /** no window moves after it */
  def stop(): Unit = {
    isStopped = true
    lock.withLock {
      while (isRunning) ended.awaitUninterruptibly()
    }
  }

  private def end(why: Throwable | Null): Unit = lock.withLock {
    failure = why
    isRunning = false
    ended.signalAll()
  }
}
