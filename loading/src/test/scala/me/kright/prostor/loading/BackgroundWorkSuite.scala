package me.kright.prostor.loading

import me.kright.prostor.vulkan.VulkanTestThread
import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.CountDownLatch

class BackgroundWorkSuite extends AnyFunSuite {
  test("one that is stopped is interrupted, and its thread is given back without the interrupt") {
    val isWorking = new CountDownLatch(1)
    val work = new BackgroundWork[String](() => {
      isWorking.countDown()
      while (!Thread.currentThread.isInterrupted) Thread.onSpinWait()
      throw new IllegalStateException("stopped")
    })
    @volatile var isLeftInterrupted = true
    val thread = new VulkanTestThread("loader")({
      work.run()
      isLeftInterrupted = Thread.interrupted()
    })
    isWorking.await()
    assert(!work.isEnded)
    work.stop()
    work.awaitEnd()
    assert(work.isEnded && work.result.isInstanceOf[IllegalStateException])
    thread.join()
    assert(!isLeftInterrupted)
  }

  test("one that is stopped before it begins never works") {
    val work = new BackgroundWork[String](() => throw new IllegalStateException("it works"))
    assert(!work.isEnded)
    work.stop()
    work.run()
    assert(work.isEnded && Option(work.result).isEmpty)
  }

  test("who waits for its end while interrupted waits still, and is interrupted after it") {
    val isWorking, mayEnd = new CountDownLatch(1)
    val work = new BackgroundWork[String](() => {
      isWorking.countDown()
      mayEnd.await()
      "made"
    })
    val worker = new VulkanTestThread("worker")(work.run())
    isWorking.await()
    @volatile var isInterruptedAfter = false
    val waiter = new VulkanTestThread("waiter")({
      Thread.currentThread.interrupt()
      work.awaitEnd()
      isInterruptedAfter = Thread.interrupted() && work.isEnded
    })
    while (!(waiter.thread.getState eq Thread.State.WAITING)) Thread.onSpinWait()
    mayEnd.countDown()
    waiter.join()
    worker.join()
    assert(isInterruptedAfter)
  }
}
