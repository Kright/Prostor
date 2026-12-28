package me.kright.prostor.loading

import me.kright.prostor.vulkan.VulkanTestThread
import org.scalatest.funsuite.AnyFunSuite

import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import scala.collection.immutable.ArraySeq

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

  test("what it is made from is let go of once it has run, failed, is refused or is stopped before its beginning") {
    val ends = ArraySeq[(String, BackgroundWork[Int] => Unit)](
      "run" -> (_.run()),
      "refused" -> (_.refuse(new IllegalStateException("full"))),
      "stopped" -> (_.stop()))
    for ((how, end) <- ends; isBroken <- ArraySeq(false, true)) {
      val (work, source) = workOfLargeSource(isBroken)
      System.gc()
      assert(!source.refersTo(null), s"$how: it is needed before the end")
      end(work)
      assert(work.isEnded)
      var tries = 0
      while (!source.refersTo(null) && tries < 50) {
        System.gc()
        Thread.sleep(10)
        tries += 1
      }
      assert(source.refersTo(null), s"$how, broken: $isBroken")
      java.lang.ref.Reference.reachabilityFence(work)
    }
  }

  private def workOfLargeSource(isBroken: Boolean): (BackgroundWork[Int], WeakReference[Array[Byte]]) = {
    val source = new Array[Byte](1 << 20)
    val work = new BackgroundWork[Int](() => if (isBroken) throw new IllegalStateException(s"${source.length}") else source.length)
    (work, new WeakReference(source))
  }
}
