package me.kright.prostor.importer.cache

import java.util.concurrent.ForkJoinPool
import java.util.concurrent.locks.ReentrantLock

/** One thread at a time makes a file, and those that came meanwhile find what it has made. */
private[importer] final class FileTurn {
  private val lock = new ReentrantLock()
  @volatile private var madeCount = 0

  /** Who waits for its turn may be interrupted.
   *
   * @param find none if the file is not there or not good */
  def findOrMake[T](find: => Option[T])(make: => T): T = {
    val before = madeCount
    find.getOrElse {
      // not `withLock`: it cannot be interrupted, and a pool would lack the threads that wait here, while the import wants them all
      ForkJoinPool.managedBlock(waiting)
      try {
        val made = if (madeCount == before) None else find
        made.getOrElse {
          val result = make
          madeCount += 1
          result
        }
      } finally lock.unlock()
    }
  }

  private def waiting: ForkJoinPool.ManagedBlocker = new ForkJoinPool.ManagedBlocker {
    override def isReleasable: Boolean = lock.isHeldByCurrentThread || lock.tryLock()

    override def block(): Boolean = {
      lock.lockInterruptibly()
      true
    }
  }
}
