package me.kright.prostor.scene

import me.kright.prostor.scene.gpu.SharedResources
import me.kright.prostor.vulkan.VulkanTestThread
import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import scala.util.Random

final class CountedThing(val key: Int, alive: AtomicInteger) extends AutoCloseable {
  alive.incrementAndGet()
  @volatile var isClosed = false

  override def close(): Unit = {
    assert(!isClosed)
    isClosed = true
    alive.decrementAndGet()
  }
}

class SharedResourcesSuite extends AnyFunSuite {
  test("equal keys have one value, closed with the last who gives it back, then made anew") {
    val alive = new AtomicInteger
    val things = new SharedResources[Int, CountedThing]
    def take(key: Int): CountedThing = things.take(key)(new CountedThing(key, alive))

    val first = take(1)
    assert((take(1) eq first) && (take(2) ne first) && (0 to 2).map(things.usersOf) == Seq(0, 2, 1))
    assert(things.values.map(_.key).toSet == Set(1, 2))
    things.give(1)
    assert(!first.isClosed)
    things.give(1)
    assert(first.isClosed && (take(1) ne first) && alive.get == 2)
    assert(intercept[IllegalStateException](things.give(3)).getMessage == "3 is given back and nobody has taken it")
  }

  test("who waits for a value whose making fails makes it") {
    val alive = new AtomicInteger
    val (begun, broken) = (new CountDownLatch(1), new CountDownLatch(1))
    val things = new SharedResources[Int, CountedThing]
    def take(key: Int): CountedThing = things.take(key) {
      if (begun.getCount > 0) {
        begun.countDown()
        broken.await()
        throw new IllegalStateException("broken")
      }
      new CountedThing(key, alive)
    }
    val failing = new VulkanTestThread("failing")(intercept[IllegalStateException](take(1)))
    begun.await()
    val waiting = new VulkanTestThread("waiting")(take(1))
    while (waiting.thread.getState.toString != "BLOCKED") Thread.onSpinWait()
    broken.countDown()
    failing.join()
    waiting.join()
    assert(alive.get == 1)
    things.give(1)
    assert(alive.get == 0 && things.values.isEmpty)
  }

  test("threads that take and give at random never see a closed value, and none is left when all are given back") {
    val alive = new AtomicInteger
    val things = new SharedResources[Int, CountedThing]
    val threads = for (seed <- 0 until 4) yield new VulkanTestThread(s"user $seed")({
      val random = new Random(seed)
      for (_ <- 0 until 20_000) {
        val key = random.nextInt(3)
        val taken = things.take(key)(new CountedThing(key, alive))
        val again = things.take(key)(new CountedThing(key, alive))
        assert((again eq taken) && !taken.isClosed && taken.key == key)
        things.give(key)
        things.give(key)
      }
    })
    threads.foreach(_.join())
    assert(alive.get == 0 && things.values.isEmpty)
  }
}
