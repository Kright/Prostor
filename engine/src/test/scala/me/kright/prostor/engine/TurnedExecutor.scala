package me.kright.prostor.engine

import java.util.concurrent.{CompletableFuture, Executor, ForkJoinPool, TimeUnit}

/** Begins no work before the next turn of the loop. A loop that waits for work therefore stands, however fast or busy the machine is, until the work gives it up and
 * begins without a turn. */
final class TurnedExecutor extends Executor {
  private var next = new CompletableFuture[Unit]
  private var count = 0
  @volatile private var late = 0

  def turns: Int = synchronized(count)

  /** how many works have begun without a turn */
  def givenUp: Int = late

  /** by the loop, once a turn */
  def turned(): Unit = {
    val before = synchronized {
      val now = next
      next = new CompletableFuture[Unit]
      count += 1
      now
    }
    before.complete(())
  }

  override def execute(work: Runnable): Unit = {
    val turn = synchronized(next).copy().orTimeout(TurnedExecutor.patience, TimeUnit.SECONDS)
    turn.whenCompleteAsync((_, noTurn) => {
      if (noTurn != null) synchronized(late += 1)
      work.run()
    }, ForkJoinPool.commonPool)
  }
}


object TurnedExecutor {
  /** seconds, more than any turn takes */
  val patience = 30
}
