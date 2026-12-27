package me.kright.prostor.loading

import java.util.concurrent.{Executor, RejectedExecutionException}

/** What is made for a change while frames go on, one at a time. All is called on the thread of the frames.
 *
 * @param isAtOnce [[begin]] makes it itself, so two runs are the same */
private[prostor] final class WorkBeside[T <: AutoCloseable](executor: Executor, isAtOnce: Boolean) extends AutoCloseable {
  private var work: BackgroundWork[T] | Null = null
  private var refused: Throwable | Null = null

  /** from [[begin]] until [[take]] gives what is made */
  def isGoingOn: Boolean = work != null || refused != null

  def begin(make: () => T): Unit = {
    val next = new BackgroundWork(make)
    if (isAtOnce) next.run()
    try {
      if (!isAtOnce) executor.execute(next)
      work = next
    } catch {
      case e: RejectedExecutionException => refused = e
    }
  }

  /** What is made, for the caller to close, or why it is not; null while there is neither. */
  def take(): T | Throwable | Null = {
    val (going, why) = (work, refused)
    if (why != null) {
      refused = null
      why
    } else if (going != null && going.isEnded) {
      work = null
      going.result
    } else null
  }

  /** what is being made is not waited for by a frame, but by this */
  override def close(): Unit = {
    val left = work
    if (left != null) {
      work = null
      left.stop()
      left.awaitEnd()
      left.result match {
        case made: AutoCloseable => made.close()
        case _ => ()
      }
    }
  }
}
