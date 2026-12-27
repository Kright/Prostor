package me.kright.prostor.loading

/** Something that is made beside a loop: begun by [[LoopWorks]], used on the thread of the loop. */
final class LoopWork[T] private[loading](val progress: WorkProgress, private[loading] val making: BackgroundWork[T]) extends AutoCloseable {
  private var made: T | Null = null
  private var whyNot: Throwable | Null = null
  private var onError: (Throwable => Unit) | Null = null
  private var isTaken = false
  private var isOpen = true

  def name: String = progress.name

  /** Null until it is made. From then on it belongs to the program, which closes it if it is to be closed. */
  def result: T | Null = made

  def isDone: Boolean = isTaken && isOpen && whyNot == null

  /** why it will never be there */
  def failure: Throwable | Null = whyNot

  def isClosed: Boolean = !isOpen

  /** `take` gets the error in place of who calls `nextFrame` */
  def onFailure(take: Throwable => Unit): this.type = {
    onError = take
    this
  }

  /** It is not wanted any more: its thread is interrupted, and what it makes all the same is closed. Nothing to [[result]] that is there. */
  override def close(): Unit = if (made == null) {
    isOpen = false
    making.stop()
  }

  /** when no thread is at it any more
   *
   * @return whether there is a failure to be told */
  private[loading] def take(): Boolean = {
    isTaken = true
    making.result match {
      case why: Throwable if isOpen => whyNot = why
      case unwanted: AutoCloseable if !isOpen => unwanted.close()
      case result if isOpen => made = result.asInstanceOf[T | Null]
      case _ => ()
    }
    whyNot != null
  }

  private[loading] def tellFailure(): Unit = {
    val (take, why) = (onError, whyNot)
    if (why != null) {
      if (take == null) throw why else take(why)
    }
  }
}


object LoopWork {
  given [T]: CanEqual[LoopWork[T] | Null, Null] = CanEqual.derived
}
