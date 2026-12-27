package me.kright.prostor.loading

/** Makes something beside the frames: run once, by any thread, and stopped by the one that has asked for it. */
private[prostor] final class BackgroundWork[T](make: () => T) extends Runnable {
  private var runner: Thread | Null = null
  private var isStopped = false
  private var isMade = false
  private var made: T | Throwable | Null = null

  /** null if it was stopped before it began */
  def result: T | Throwable | Null = synchronized(made)

  def isEnded: Boolean = synchronized(runner == null && (isStopped || isMade))

  override def run(): Unit = if (begin()) {
    val result = try make() catch { case e: Throwable => e }
    end(result)
  }

  /** it ends so without a beginning */
  def refuse(why: Throwable): Unit = end(why)

  /** It never begins, or is interrupted and ends soon. */
  def stop(): Unit = synchronized {
    isStopped = true
    val thread = runner
    if (thread != null) thread.interrupt()
  }

  /** Returns when no thread is at it. An interrupt meanwhile is kept for later. */
  def awaitEnd(): Unit = synchronized {
    var wasInterrupted = false
    while (runner != null) {
      try wait() catch { case _: InterruptedException => wasInterrupted = true }
    }
    if (wasInterrupted) Thread.currentThread.interrupt()
  }

  private def begin(): Boolean = synchronized {
    if (!isStopped) runner = Thread.currentThread
    !isStopped
  }

  private def end(result: T | Throwable): Unit = synchronized {
    made = result
    isMade = true
    runner = null
    // the interrupt was for this work, not for what the thread does next
    if (isStopped) Thread.interrupted()
    notifyAll()
  }
}
