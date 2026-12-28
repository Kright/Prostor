package me.kright.prostor.loading

/** Makes something beside the frames: run once, by any thread, and stopped by the one that has asked for it. */
private[prostor] final class BackgroundWork[T](make: () => T) extends Runnable {
  /** let go of as it begins or can begin no more: what it has captured may be large, and this lives as long as what was made */
  private var toMake: (() => T) | Null = make
  private var runner: Thread | Null = null
  private var isStopped = false
  private var isMade = false
  private var made: T | Throwable | Null = null

  /** null if it was stopped before it began */
  def result: T | Throwable | Null = synchronized(made)

  def isEnded: Boolean = synchronized(runner == null && (isStopped || isMade))

  override def run(): Unit = {
    val make = begin()
    if (make != null) end(try make() catch { case e: Throwable => e })
  }

  /** it ends so without a beginning */
  def refuse(why: Throwable): Unit = end(why)

  /** It never begins, or is interrupted and ends soon. */
  def stop(): Unit = synchronized {
    isStopped = true
    val thread = runner
    if (thread != null) thread.interrupt() else toMake = null
  }

  /** Returns when no thread is at it. An interrupt meanwhile is kept for later. */
  def awaitEnd(): Unit = synchronized {
    var wasInterrupted = false
    while (runner != null) {
      try wait() catch { case _: InterruptedException => wasInterrupted = true }
    }
    if (wasInterrupted) Thread.currentThread.interrupt()
  }

  /** null if there is nothing to be made any more */
  private def begin(): (() => T) | Null = synchronized {
    val make = toMake
    toMake = null
    if (make != null) runner = Thread.currentThread
    make
  }

  private def end(result: T | Throwable): Unit = synchronized {
    toMake = null
    made = result
    isMade = true
    runner = null
    // the interrupt was for this work, not for what the thread does next
    if (isStopped) Thread.interrupted()
    notifyAll()
  }
}
