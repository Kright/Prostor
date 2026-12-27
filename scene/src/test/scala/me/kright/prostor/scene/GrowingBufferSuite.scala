package me.kright.prostor.scene

import me.kright.prostor.scene.gpu.{GrowingBuffer, RangePool}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.{ints, read, withScope}

import java.lang.foreign.{MemorySegment, ValueLayout}
import java.util.concurrent.atomic.AtomicBoolean
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class GrowingBufferSuite extends VulkanDeviceSuite {
  private def fill(value: Int => Int)(segment: MemorySegment): Unit = {
    for (i <- 0 until (segment.byteSize / 4).toInt) segment.setAtIndex(ValueLayout.JAVA_INT, i, value(i))
  }

  private def newest(buffer: GrowingBuffer[VulkanBuffer[Int]])(using VulkanDevice): Seq[Int] = withScope { scope =>
    val readback = scope(new VulkanReadback("test/read", buffer.count * 4L))
    device.queue.run("test/read")(list => list.read(buffer.complete(list).all, readback))
    ints(readback.await())
  }

  deviceTest("three growths before a list: each number stays in its place, those written between the growths and into old holes too") {
    withScope { scope =>
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 4))
      buffer.write(0, 4)(fill(i => i))
      buffer.reserve(5)
      buffer.write(4, 4)(fill(i => 10 + i))
      buffer.reserve(13)
      buffer.write(8, 5)(fill(i => 20 + i))
      buffer.write(1, 2)(fill(i => 30 + i))
      buffer.reserve(40)
      buffer.write(30, 10)(fill(i => 40 + i))
      buffer.write(6, 4)(fill(i => 50 + i))
      assert(buffer.count == 40)

      val found = newest(buffer)
      assert(found.take(13) == Seq(0, 30, 31, 3, 10, 11, 50, 51, 52, 53, 22, 23, 24))
      assert(found.drop(30) == Seq.tabulate(10)(40 + _))
      assert(newest(buffer) == found)
    }
  }

  deviceTest("indices of 16 bits grow too") {
    withScope { scope =>
      val indices = scope(GrowingBuffer.ofIndices("test/indices", VulkanIndexType.UInt16, 3))
      indices.write(0, 3)(segment => for (i <- 0 until 3) segment.setAtIndex(ValueLayout.JAVA_SHORT, i, (i + 1).toShort))
      indices.reserve(4)
      indices.write(3, 1)(_.set(ValueLayout.JAVA_SHORT, 0L, 4.toShort))
      device.queue.run("test/grow")(indices.complete(_))
      assert(indices.count == 6)
      val all = withScope { inner =>
        val readback = inner(new VulkanReadback("test/read", 12))
        device.queue.run("test/read")(list => list.read(indices.complete(list).all, readback))
        ints(readback.await())
      }
      assert(all.take(2) == Seq(1 | 2 << 16, 3 | 4 << 16))
    }
  }

  deviceTest("a list in flight reads the old buffer to its end, then only the new one is left") {
    withScope { scope =>
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 1000))
      val early = scope(new VulkanReadback("test/early", 4000))
      val gate = scope(new VulkanTestGate)
      buffer.write(0, 1000)(fill(i => i))
      device.queue.flush().await()

      gate.holding {
        device.queue.run("test/early")(list => list.read(buffer.complete(list).all, early))
        buffer.reserve(1001)
        val old = device.lifetimes.live.filter(_.label == "test/ints")
        assert(old.size == 2)
        device.queue.run("test/grow")(buffer.complete(_))
        buffer.write(0, 1000)(fill(i => -i))
        device.queue.flush()
        assert(!old.exists(_.isClosed) && early.ready == null)
      }
      assert(ints(early.await()) == (0 until 1000))
      assert(newest(buffer).take(1000) == (0 until 1000).map(-_))
      for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
      assert(device.lifetimes.live.count(_.label == "test/ints") == 1 && device.lifetimes.waitingCount == 0)
    }
  }

  deviceTest("a write into an old place after the copy is recorded is not lost: before its submit, after it, begun before the growth") {
    withScope { scope =>
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 8))
      buffer.write(0, 8)(fill(i => i))
      device.queue.flush()

      buffer.write(6, 1) { segment =>
        if (buffer.count == 8) {
          buffer.reserve(9)
          val copying = device.queue.record("test/grow")(buffer.complete(_))
          buffer.write(1, 1)(fill(_ => 100))
          device.queue.submit(copying)
          buffer.write(2, 1)(fill(_ => 200))
        }
        fill(_ => 600)(segment)
      }
      assert(newest(buffer).take(8) == Seq(0, 100, 200, 3, 4, 5, 600, 7))
    }
  }

  deviceTest("loaders take, write and give ranges while the buffer grows and lists run: each finds at last what it has written") {
    withScope { scope =>
      val pool = new RangePool("test/numbers", limit = 1 << 20)
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 16))
      val stop = new AtomicBoolean(false)
      val loaders = Seq.tabulate(4) { seed =>
        val random = new Random(seed)
        val kept = ArrayBuffer[(first: Int, value: Int, count: Int)]()
        val thread = new VulkanTestThread(s"loader $seed")({
          var round = 0
          while (round < 400 && !stop.get) {
            val count = 1 + random.nextInt(200)
            val first = pool.take(count)
            buffer.reserve(first + count)
            val value = seed * 1_000_000 + round * 1000
            buffer.write(first, count)(fill(i => value + i))
            kept += ((first = first, value = value, count = count))
            if (random.nextInt(3) == 0) {
              val done = kept.remove(random.nextInt(kept.size))
              device.lifetimes.closeLater(() => pool.give(done.first, done.count))
            }
            round += 1
          }
        })
        (thread = thread, kept = kept)
      }
      try while (loaders.exists(_.thread.thread.isAlive)) device.queue.run("test/frame")(buffer.complete(_)).await()
      finally stop.set(true)
      loaders.foreach(_.thread.join())

      val found = newest(buffer)
      info(s"${buffer.count} elements at last, ${pool.end} of them used, ${pool.holeCount} holes")
      for (loader <- loaders; range <- loader.kept) {
        assert(found.slice(range.first, range.first + range.count) == Seq.tabulate(range.count)(range.value + _))
      }
    }
  }

  deviceTest("a list given up takes its copies with it, and the next one makes them again: a body that threw, a close, a growth in between") {
    withScope { scope =>
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 4))
      buffer.write(0, 4)(fill(i => i))
      buffer.reserve(5)
      buffer.write(4, 4)(fill(i => 4 + i))
      intercept[IllegalStateException](device.queue.run("test/broken") { list =>
        buffer.complete(list)
        throw new IllegalStateException("broken")
      })
      device.queue.record("test/unwanted")(buffer.complete(_)).close()
      buffer.write(1, 1)(fill(_ => 10))
      buffer.reserve(9)
      buffer.write(8, 8)(fill(i => 8 + i))
      device.queue.record("test/unwanted")(buffer.complete(_)).close()
      assert(newest(buffer) == Seq(0, 10) ++ (2 until 16))

      device.queue.record("test/without a growth")(buffer.complete(_)).close()
      assert(newest(buffer) == Seq(0, 10) ++ (2 until 16))
      for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
      assert(device.lifetimes.live.count(_.label == "test/ints") == 1)
    }
  }

  deviceTest("elements past the room, and a growth after the close, are refused by the label") {
    withScope { scope =>
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 8))
      val refused = intercept[IllegalArgumentException](buffer.write(5, 4)(_ => ()))
      assert(refused.getMessage.contains("test/ints: 4 elements from 5 are written and there is room for 8"))
      buffer.close()
      assert(intercept[IllegalStateException](buffer.reserve(9)).getMessage == "test/ints is closed and is asked to grow")
    }
  }

  deviceTest("a write that throws leaves nothing pending") {
    withScope { scope =>
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 8))
      assert(intercept[IllegalStateException](buffer.write(0, 8)(_ => throw new IllegalStateException("broken file"))).getMessage == "broken file")
      assert(device.uploads.isEmpty && device.lifetimes.oldest == null)
    }
  }
}
