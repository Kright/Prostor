package me.kright.prostor.loading

import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{CountDownLatch, RejectedExecutionException}

class LoopWorksSuite extends AnyFunSuite {
  test("a result is there from an update on, and not when it is made") {
    val executor = new HeldExecutor
    val works = new LoopWorks(executor)
    val work = works.begin("map")(_ => "a map")
    executor.runAll()
    assert(!work.isDone && work.result == null)
    works.update()
    assert(work.isDone && work.result.nn == "a map" && !works.loading.isGoingOn)
  }

  test("works at once are done when they are begun, and an error waits for the update there too") {
    val works = new LoopWorks(_ => fail("the executor"), isAtOnce = true)
    assert(works.begin("map")(_ => "a map").result.nn == "a map")
    val broken = works.begin[String]("broken")(_ => throw new IllegalStateException("no such map"))
    assert(broken.failure.nn.getMessage == "no such map" && !broken.isDone)
    assert(intercept[IllegalStateException](works.update()) eq broken.failure)
    works.update()
  }

  test("errors: one an update is thrown, one is taken by who asks, that of a closed work is told to nobody") {
    val executor = new HeldExecutor
    val works = new LoopWorks(executor)
    def broken(name: String): LoopWork[String] = works.begin(name)(_ => throw new IllegalStateException(name))
    var taken = ""
    broken("a").onFailure(why => taken += why.getMessage)
    val closed = broken("b")
    broken("c")
    broken("d")
    val closedLate = broken("e")
    executor.runAll()
    closed.close()
    assert(intercept[IllegalStateException](works.update()).getMessage == "c" && taken == "a")
    assert(intercept[IllegalStateException](works.update()).getMessage == "d")
    closedLate.close()
    works.update()
    assert(taken == "a" && closed.failure == null)
  }

  test("an executor that takes no work is an error of the work, explained as others are") {
    val works = new LoopWorks(_ => throw new RejectedExecutionException("full"))
    val work = works.begin("map", explain = why => new IllegalArgumentException("explained", why))(_ => "a map")
    val why = intercept[IllegalArgumentException](works.update())
    assert((why eq work.failure) && why.getCause.nn.getMessage == "map: the executor takes no work")
    assert(!works.loading.isGoingOn)
  }

  test("what a closed work makes all the same is closed; what the program has got already is the program's") {
    val executor = new HeldExecutor
    val works = new LoopWorks(executor)
    val closes = new AtomicInteger
    def begin(): LoopWork[AutoCloseable] = works.begin("map")(_ => () => closes.incrementAndGet())
    val unwanted = begin()
    executor.runAll()
    unwanted.close()
    works.update()
    assert(closes.get == 1 && unwanted.isClosed && unwanted.result == null)
    val wanted = begin()
    executor.runAll()
    works.update()
    wanted.close()
    works.close()
    assert(closes.get == 1 && wanted.result != null)
    val left = begin()
    executor.runAll()
    works.close()
    assert(closes.get == 2 && left.isClosed)
  }

  test("to close them interrupts what is going on and waits for its end; what has not begun never begins") {
    val executor = new HeldExecutor
    val works = new LoopWorks(executor)
    val isWorking = new CountDownLatch(1)
    @volatile var steps = ""
    works.begin("slow") { _ =>
      isWorking.countDown()
      try Thread.sleep(60_000) catch {
        case _: InterruptedException =>
          Thread.sleep(100)
          steps += "ended "
      }
    }
    works.begin("late")(_ => steps += "begun ")
    val thread = executor.begin()
    isWorking.await()
    works.close()
    steps += "closed "
    executor.runAll()
    thread.join()
    assert(steps == "ended closed ")
  }
}
