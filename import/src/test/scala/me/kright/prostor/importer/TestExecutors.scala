package me.kright.prostor.importer

import java.util.concurrent.*
import scala.util.Using

object TestExecutors {
  /** `action` with every kind of executor that a program may give, each by its name */
  def each(action: (name: String, executor: Executor) => Unit): Unit = {
    action("the thread of the caller", _.run())
    action("runs nothing", _ => ())
    action("refuses", _ => throw RejectedExecutionException())
    for (threads <- Vector(1, 16)) {
      pool(threads)(action(s"$threads threads", _))
    }
    pool(threads = 2) { executor =>
      val release = CountDownLatch(1)
      for (_ <- 0 until 100) executor.execute(() => release.await())
      try action("a queue full of other work", executor) finally release.countDown()
    }
    pool(threads = 1) { executor =>
      within(executor)(action("called from its only thread", executor))
    }
    within(ForkJoinPool.commonPool)(action("called from the common pool", ForkJoinPool.commonPool))
  }

  def pool[T](threads: Int)(action: ExecutorService => T): T =
    Using.resource(Executors.newFixedThreadPool(threads))(action)

  def within[T](executor: ExecutorService)(action: => T): T =
    (executor.submit((() => action): Callable[T])).get(60, TimeUnit.SECONDS)
}
