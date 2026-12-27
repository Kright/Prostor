package me.kright.prostor.loading

import java.util.concurrent.{Executor, RejectedExecutionException}
import scala.collection.mutable.ArrayBuffer

/** What is made beside a loop, as much at once as the executor has threads for. All is called on the thread of the loop.
 *
 * @param isAtOnce [[begin]] returns when all is done, so two runs are the same */
final class LoopWorks(val executor: Executor, val isAtOnce: Boolean = false) extends AutoCloseable {
  val loading: LoadingProgress = new LoadingProgress
  private val going = ArrayBuffer[LoopWork[?]]()
  /** and nobody has been told */
  private val failed = new java.util.ArrayDeque[LoopWork[?]]()

  /** @param make    on a thread of the executor; it may tell how far it is
   *  @param explain what is thrown in place of an error of it */
  def begin[T](name: String, explain: Throwable => Throwable = identity)(make: WorkProgress => T): LoopWork[T] = {
    val progress = loading.begin(name)

    val making = new BackgroundWork[T](() => try make(progress) catch { case e: Throwable => throw explain(e) })
    val work = new LoopWork[T](progress, making)
    going += work
    if (isAtOnce) {
      making.run()
      takeEnded()
    } else {
      try executor.execute(making) catch {
        case e: RejectedExecutionException => making.refuse(explain(new RejectedExecutionException(s"$name: the executor takes no work", e)))
      }
    }
    work
  }

  /** Once a frame. What is made by now is there after it. An error is thrown, one a call, unless [[LoopWork.onFailure]] takes it. */
  def update(): Unit = {
    takeEnded()
    loading.update()
    while (!failed.isEmpty) {
      val work = failed.removeFirst()
      if (!work.isClosed) work.tellFailure()
    }
  }

  /** Stops them all and waits for their ends. */
  override def close(): Unit = {
    going.foreach(_.close())
    going.foreach(_.making.awaitEnd())
    takeEnded()
  }

  private def takeEnded(): Unit = {
    var i = 0
    while (i < going.length) {
      val work = going(i)
      if (work.making.isEnded) {
        going.remove(i)
        if (work.take()) failed.add(work)
        loading.end(work.progress)
      } else i += 1
    }
  }
}
