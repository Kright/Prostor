package me.kright.prostor.scene

import me.kright.prostor.scene.pipeline.SideBySide
import me.kright.prostor.vulkan.VulkanTestThread
import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{CountDownLatch, Executor, Executors, RejectedExecutionException, TimeUnit}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

class SideBySideSuite extends AnyFunSuite {
  private def jobs(count: Int)(job: Int => Unit): ArraySeq[() => Unit] = ArraySeq.tabulate(count)(i => () => job(i))

  private def await(latch: CountDownLatch): Unit = assert(latch.await(10, TimeUnit.SECONDS))

  private def withThreads(count: Int)(body: Executor => Unit): Unit = Using.resource(Executors.newFixedThreadPool(count).nn)(body)

  test("each job is done once, by as many threads as may help and the one that asks, and no more") {
    withThreads(8) { threads =>
      val together = new CountDownLatch(4)
      val (running, most) = (new AtomicInteger, new AtomicInteger)
      val done = ArraySeq.fill(40)(new AtomicInteger)
      new SideBySide(threads, mostHelpers = 3).run(jobs(40) { i =>
        val now = running.incrementAndGet()
        most.accumulateAndGet(now, Math.max(_, _))
        together.countDown()
        await(together)
        done(i).incrementAndGet()
        running.decrementAndGet()
      })
      assert(done.forall(_.get == 1) && most.get == 4)
    }
  }

  test("there is help for each that asks, one after another, and after an executor had no room for a while") {
    withThreads(1) { thread =>
      val refused = new AtomicInteger
      val full: Executor = work => if (refused.incrementAndGet() <= 3) throw new RejectedExecutionException else thread.execute(work)
      val beside = new SideBySide(full, mostHelpers = 1)
      for (_ <- 0 until 3) beside.run(jobs(2)(_ => ()))
      for (_ <- 0 until 20) {
        val both = new CountDownLatch(2)
        beside.run(jobs(2) { _ =>
          both.countDown()
          await(both)
        })
      }
    }
  }

  test("an executor that is busy for good, one that takes nothing and one that works here and now are enough") {
    val refusing: Executor = _ => throw new RejectedExecutionException
    for (executor <- Seq[Executor](_ => (), refusing, _.run())) {
      val done = ArrayBuffer[Int]()
      val beside = new SideBySide(executor, mostHelpers = 2)
      for (_ <- 0 until 3) beside.run(jobs(5)(done += _))
      assert(done == Seq.fill(3)(0 until 5).flatten)
    }
  }

  test("what is wrong with the executor itself is thrown, when the one that has come to help is done") {
    withThreads(1) { thread =>
      val (called, ended) = (new AtomicInteger, new AtomicInteger)
      val begun = new CountDownLatch(1)
      val breaking: Executor = work => if (called.getAndIncrement() == 0) {
        thread.execute(work)
        await(begun)
      } else throw new IllegalStateException("broken")
      val why = intercept[IllegalStateException] {
        new SideBySide(breaking, mostHelpers = 2).run(jobs(9) { _ =>
          begun.countDown()
          Thread.sleep(100)
          ended.incrementAndGet()
        })
      }
      assert(why.getMessage == "broken" && ended.get == 1)
    }
  }

  test("jobs that bring jobs do not wait for each other for ever, with one thread too") {
    withThreads(1) { thread =>
      val done = new AtomicInteger
      val beside = new SideBySide(thread, mostHelpers = 1)
      val from = new CountDownLatch(1)
      thread.execute { () =>
        beside.run(jobs(6)(_ => beside.run(jobs(6)(_ => done.incrementAndGet()))))
        from.countDown()
      }
      beside.run(jobs(6)(_ => beside.run(jobs(6)(_ => done.incrementAndGet()))))
      await(from)
      assert(done.get == 72)
    }
  }

  test("who has helped one goes on to help another") {
    withThreads(1) { thread =>
      val beside = new SideBySide(thread, mostHelpers = 1)
      val (isLongBegun, isHelped) = (new CountDownLatch(1), new CountDownLatch(1))
      val helping = new VulkanTestThread("short")({
        await(isLongBegun)
        // the only helper is at the first batch by now
        val asking = Thread.currentThread
        beside.run(jobs(2)(_ => if (Thread.currentThread eq asking) await(isHelped) else isHelped.countDown()))
      })
      beside.run(jobs(2) { _ =>
        isLongBegun.countDown()
        if (Thread.currentThread.getName.nn.startsWith("pool")) Thread.sleep(100) else await(isHelped)
      })
      helping.join()
    }
  }

  for (failsLast <- Seq(1, 3)) test(s"of the errors of jobs 1 and 3 that of 1 is thrown, if $failsLast fails last, when all that was begun has ended, and no more is begun") {
    withThreads(3) { threads =>
      val begun = new CountDownLatch(4)
      val otherFailed = new CountDownLatch(1)
      val (ended, called) = (new AtomicInteger, new AtomicInteger)
      val why = intercept[IllegalStateException] {
        new SideBySide(threads, mostHelpers = 3).run(jobs(100) { i =>
          called.incrementAndGet()
          begun.countDown()
          await(begun)
          if (i == 4 - failsLast) {
            otherFailed.countDown()
            throw new IllegalStateException(s"of $i")
          }
          await(otherFailed)
          Thread.sleep(50)
          ended.incrementAndGet()
          if (i == failsLast) throw new IllegalStateException(s"of $i")
        })
      }
      assert(why.getMessage == "of 1" && ended.get == 3 && called.get == 4)
    }
  }

  test("an interrupt of the one that asks ends it when what was begun has ended, and those who help are not interrupted") {
    withThreads(1) { thread =>
      val begun = new CountDownLatch(2)
      val (called, ended) = (new AtomicInteger, new AtomicInteger)
      val asking = Thread.currentThread
      intercept[InterruptedException] {
        new SideBySide(thread, mostHelpers = 1).run(jobs(50) { _ =>
          called.incrementAndGet()
          begun.countDown()
          await(begun)
          if (Thread.currentThread eq asking) asking.interrupt()
          else {
            Thread.sleep(100)
            assert(!Thread.currentThread.isInterrupted)
          }
          ended.incrementAndGet()
        })
      }
      assert(called.get == 2 && ended.get == 2 && !Thread.currentThread.isInterrupted)
    }
  }
}
