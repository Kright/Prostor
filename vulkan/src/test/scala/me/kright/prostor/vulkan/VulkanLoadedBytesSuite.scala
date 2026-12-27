package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*

import java.lang.management.ManagementFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean

class VulkanLoadedBytesSuite extends VulkanDeviceSuite {
  private val stagingBytes = 64 * 1024
  private val loadedBytes = 16 * 1024

  override protected def needs: VulkanNeeds = VulkanNeeds(stagingBytes = stagingBytes, loadedBytes = loadedBytes)

  /** @return the most that went with a submit, of writes of `bytes` each by every loader */
  private def mostAtOnce(loaders: Int, bytes: Int)(using VulkanDevice): Long = withScope { scope =>
    val isEnough = new AtomicBoolean
    val buffers = Vector.tabulate(loaders)(t => scope(new VulkanBuffer[Int](s"test/loaded $t", bytes / 4)))
    val frames = scope(new VulkanTestFrames)
    val threads = buffers.map(buffer => new VulkanTestThread(buffer.label)({
      while (!isEnough.get) {
        device.uploads.awaitRoom(bytes)(device.uploads.write(buffer.all)(i => i))
        Thread.sleep(0, 100_000)
      }
    }))
    val deadlineNs = System.nanoTime() + 30_000_000_000L
    while (frames.countInTime < 40 && System.nanoTime() < deadlineNs) {
      Thread.sleep(5)
      frames.frame()
    }
    isEnough.set(true)
    threads.foreach(_.join())
    frames.mostUploaded()
  }

  deviceTest("loaders beside frames send no more than loadedBytes with a submit") {
    val most = mostAtOnce(loaders = 3, bytes = 4096)
    assert(most > 4096 && most <= loadedBytes)
  }

  deviceTest("a write larger than loadedBytes, or than the staging, goes alone") {
    for (bytes <- Seq(20 * 1024, 100 * 1024)) assert(mostAtOnce(loaders = 2, bytes = bytes) == bytes)
  }

  for ((when, isBegun) <- Seq("not begun yet" -> false, "still going on" -> true)) {
    deviceTest(s"a write that is let through and is $when in a submit has its room in the next one") {
      withScope { scope =>
        val buffer = scope(new VulkanBuffer[Int]("test/loaded", loadedBytes / 4))
        val letThrough = new CountDownLatch(1)
        val mayEnd = new CountDownLatch(1)

        def pause(): Unit = {
          letThrough.countDown()
          mayEnd.await()
        }

        val writer = new VulkanTestThread("writer")(device.uploads.awaitRoom(loadedBytes) {
          if (!isBegun) pause()
          device.uploads.writeBytes(buffer.all)(_ => if (isBegun) pause())
        })
        letThrough.await()

        var submittedNs = System.nanoTime()
        var longestNs = 0L

        def frame(): Unit = {
          device.queue.run("test/frame")(_ => ())
          longestNs = Math.max(longestNs, System.nanoTime() - submittedNs)
          submittedNs = System.nanoTime()
        }

        frame()
        val next = new VulkanTestThread("next")(device.uploads.awaitRoom(4)(()))
        for (_ <- 0 until 10) {
          Thread.sleep(2)
          frame()
        }
        val waits = next.thread.isAlive
        mayEnd.countDown()
        writer.join()
        frame()
        frame()
        next.join()
        assume(longestNs < 90_000_000L, "a loader does not wait for frames so late")
        assert(waits)
      }
    }
  }

  deviceTest("the owner never waits for room, nor does a loader while nothing is submitted") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/loaded", loadedBytes / 4))

      def load(): Unit = for (_ <- 0 until 2) device.uploads.awaitRoom(loadedBytes)(device.uploads.write(buffer.all)(i => i))

      def waits: Long = ManagementFactory.getThreadMXBean.nn.getThreadInfo(Thread.currentThread.threadId).nn.getWaitedCount

      device.queue.run("test/frame")(_ => ())
      val before = waits
      load()
      assert(waits == before)

      device.queue.run("test/frame")(_ => ())
      val loader = new VulkanTestThread("loader")(load())
      loader.thread.join(10_000)
      assert(!loader.thread.isAlive)
      loader.join()
    }
  }
}
