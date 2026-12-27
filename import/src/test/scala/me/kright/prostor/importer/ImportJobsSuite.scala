package me.kright.prostor.importer

import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}
import java.util.concurrent.{ConcurrentHashMap, CountDownLatch, Executor, TimeUnit}
import scala.collection.immutable.ArraySeq

class ImportJobsSuite extends AnyFunSuite {
  test("jobs, and those they push, are all done once when run returns, whatever the executor does") {
    TestExecutors.each { (name, executor) =>
      val jobs = ImportJobs(executor)
      val done = ConcurrentHashMap[Int, Integer]()
      def job(number: Int): () => Unit = () => {
        done.merge(number, 1, Integer.sum(_, _))
        for (child <- 2 * number to 2 * number + 1 if child < 2000) jobs.push(job(child))
      }
      jobs.push(job(1))
      jobs.run()
      assert(done.size == 1999, name)
      assert((1 until 2000).forall(done.get(_) == 1), name)
    }
  }

  test("the last job follows all its parts, at once if there are none") {
    TestExecutors.each { (name, executor) =>
      val jobs = ImportJobs(executor)
      val doneBefore = ConcurrentHashMap[Int, Int]()
      for (count <- Vector(0, 1, 50)) {
        val done = AtomicInteger()
        val parts = ArraySeq.fill(count)(() => { done.incrementAndGet(); () })
        jobs.push(parts, last = () => doneBefore.put(count, done.get))
      }
      jobs.run()
      assert(Vector(0, 1, 50).forall(count => doneBefore.get(count) == count), name)
    }
  }

  test("what is pushed last is begun first: an image is finished before the next one is decoded") {
    val order = StringBuilder()
    for (executor <- Vector[Executor](_.run(), _ => ())) {
      val jobs = ImportJobs(executor)
      for (image <- Vector('c', 'b', 'a')) {
        jobs.push { () =>
          order += image
          for (strip <- Vector('2', '1')) jobs.push(() => order += strip)
        }
      }
      jobs.run()
      assert(order.result() == "a12b12c12")
      order.clear()
    }
  }

  test("an executor that runs a helper at once does not do it inside of a job") {
    var depth = 0
    val jobs = ImportJobs(_.run())
    def job(level: Int): () => Unit = () => {
      depth += 1
      assert(depth == 1)
      if (level < 5) for (_ <- 0 until 3) jobs.push(job(level + 1))
      depth -= 1
    }
    jobs.push(job(0))
    jobs.run()
  }

  test("work is shared: with 3 threads and the caller 4 jobs run at once") {
    assume(Runtime.getRuntime.availableProcessors >= 4)
    TestExecutors.pool(threads = 3) { executor =>
      val jobs = ImportJobs(executor)
      val together = CountDownLatch(4)
      for (_ <- 0 until 4) jobs.push { () =>
        together.countDown()
        assert(together.await(20, TimeUnit.SECONDS))
      }
      jobs.run()
    }
  }

  test("after a failure nothing is begun, and it is thrown when what was begun has ended") {
    TestExecutors.pool(threads = 1) { executor =>
      val jobs = ImportJobs(executor)
      val caller = Thread.currentThread
      val helperBegan = CountDownLatch(1)
      val helperEnded, lateBegan = AtomicBoolean()
      jobs.push(() => lateBegan.set(true))
      for (_ <- 0 until 2) jobs.push { () =>
        if (Thread.currentThread eq caller) {
          helperBegan.await()
          throw IllegalStateException("spoilt")
        } else {
          helperBegan.countDown()
          Thread.sleep(100)
          jobs.push(() => lateBegan.set(true))
          helperEnded.set(true)
        }
      }
      val problem = intercept[IllegalStateException](jobs.run())
      assert(helperEnded.get && !lateBegan.get)
      assert(problem.getMessage == "spoilt")
    }
  }

  test("a helper that comes after the end finds nothing") {
    val queue = java.util.ArrayDeque[Runnable]()
    val jobs = ImportJobs(queue.add(_))
    val done = AtomicInteger()
    for (_ <- 0 until 10) jobs.push(() => { done.incrementAndGet(); () })
    jobs.run()
    assert(!queue.isEmpty)
    queue.forEach(_.run())
    assert(done.get == 10)
  }

  test("an interrupt of the caller at work: no more jobs are begun") {
    val jobs = ImportJobs(_ => ())
    val lateBegan = AtomicBoolean()
    jobs.push(() => lateBegan.set(true))
    jobs.push(() => Thread.currentThread.interrupt())
    intercept[InterruptedException](jobs.run())
    assert(!lateBegan.get && !Thread.interrupted())
  }

  test("an interrupt of the caller while it waits: it waits on for what was begun") {
    TestExecutors.pool(threads = 1) { executor =>
      val jobs = ImportJobs(executor)
      val caller = Thread.currentThread
      val helperBegan = CountDownLatch(1)
      val helperEnded = AtomicBoolean()
      for (_ <- 0 until 2) jobs.push { () =>
        if (Thread.currentThread eq caller) {
          helperBegan.await()
        } else {
          helperBegan.countDown()
          Thread.sleep(50)
          caller.interrupt()
          Thread.sleep(50)
          helperEnded.set(true)
        }
      }
      intercept[InterruptedException](jobs.run())
      assert(helperEnded.get && !Thread.interrupted())
    }
  }

  test("an interrupted helper leaves, the caller does the rest") {
    TestExecutors.pool(threads = 1) { executor =>
      val jobs = ImportJobs(executor)
      val caller = Thread.currentThread
      val helperBegan = CountDownLatch(1)
      val byCaller = AtomicInteger()
      for (_ <- 0 until 10) jobs.push { () =>
        if (Thread.currentThread eq caller) {
          helperBegan.await()
          byCaller.incrementAndGet()
        } else {
          Thread.currentThread.interrupt()
          helperBegan.countDown()
        }
      }
      jobs.run()
      assert(byCaller.get >= 1)
    }
  }
}
