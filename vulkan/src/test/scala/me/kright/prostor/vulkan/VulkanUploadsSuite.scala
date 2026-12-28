package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.vkCmdCopyBuffer
import org.lwjgl.vulkan.VkBufferCopy

import java.lang.foreign.ValueLayout
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import scala.util.{Random, Using}

class VulkanUploadsSuite extends VulkanDeviceSuite {
  private val stagingBytes = 4096

  override protected def needs: VulkanNeeds = VulkanNeeds(stagingBytes = stagingBytes)

  deviceTest("two threads load with no frame: they make, fill, await and close while the owner only flushes") {
    val loading = new AtomicInteger(2)
    val threads = for (t <- 0 until 2) yield new VulkanTestThread(s"loader $t")({
      try {
        for (round <- 0 until 200) {
          val buffer = new VulkanBuffer[Int](s"test/loader $t", 1 + round % 300)
          device.uploads.write(buffer.all)(i => i * round + t)
          val ticket = device.uploads.write(buffer.slice(0, 1))(_ => t)
          ticket.await()
          assert(ticket.isDone)
          buffer.close()
        }
      } finally loading.decrementAndGet()
    })
    while (loading.get() > 0) {
      device.queue.flush()
      Thread.onSpinWait()
    }
    threads.foreach(_.join())
    device.queue.flush()
    assert(device.lifetimes.waitingCount == 0 && device.lifetimes.oldest == null)
  }

  deviceTest("what several threads have written at once is all there") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/shared", 4 * 1000))
      val threads = for (t <- 0 until 4) yield new VulkanTestThread(s"writer $t")({
        for (part <- 0 until 100) device.uploads.write(buffer.slice(1000 * t + 10 * part, 10))(i => 1000 * t + 10 * part + i)
      })
      threads.foreach(_.join())
      assert(read(buffer.all) == Seq.tabulate(4000)(i => i))
    }
  }

  deviceTest("a mesh closed after a cancelled load, before anything was sent, outlives the copy into it") {
    val mesh = new VulkanBuffer[Int]("test/mesh", 100)
    val written = device.uploads.write(mesh.all)(i => i)
    mesh.close()
    device.lifetimes.collect()
    assert(device.lifetimes.waitingCount == 1 && device.lifetimes.oldest.nn == "uploads")
    written.await()
    assert(device.lifetimes.waitingCount == 0 && device.lifetimes.oldest == null)
  }

  deviceTest("a mesh closed while it is being written outlives the copy, though a submit came in between") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val other = scope(new VulkanBuffer[Int]("test/other", 1))
      val mesh = new VulkanBuffer[Int]("test/mesh", 1)
      val write = device.uploads.begin(mesh.all)
      device.uploads.write(other.all)(_ => 1)
      mesh.close()
      device.queue.flush().await()
      assert(device.lifetimes.waitingCount == 1)

      write.segment.set(ValueLayout.JAVA_INT, write.offset, 7)
      val ticket = device.uploads.commit(write)
      gate.holding {
        val held = device.queue.run("test/held")(_ => ())
        assert(held.value == ticket.value && device.lifetimes.waitingCount == 1)
      }
      ticket.await()
      assert(device.lifetimes.waitingCount == 0)
    }
  }

  deviceTest("a mesh closed at the very moment its upload begins outlives the copy, though a submit came in between") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val other = scope(new VulkanBuffer[Int]("test/other", 1))
      device.uploads.write(other.all)(_ => 1)
      val mesh = new VulkanBuffer[Int]("test/mesh", 1)
      val write = device.uploads.begin(new VulkanBufferPart {
        override def buffer: VulkanResource = mesh
        override def raw: VulkanRawBuffer = mesh.raw
        override def firstByte: Long = 0L
        override def bytes: Long = {
          mesh.close()
          4L
        }
      })
      device.queue.flush().await()
      assert(device.lifetimes.waitingCount == 1)
      device.uploads.commit(write).await()
      assert(device.lifetimes.waitingCount == 0)
    }
  }

  deviceTest("a write is committed or given up once") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val uses = Seq[VulkanUploadWrite => Any](device.uploads.commit, device.uploads.giveUp)
      for (first <- uses; second <- uses) {
        val write = device.uploads.begin(buffer.all)
        first(write)
        assert(intercept[IllegalStateException](second(write)).getMessage == "an upload is committed or given up once")
      }
      device.queue.flush()
    }
  }

  deviceTest("loaders that finish out of order, give up, close early and record lists lose nothing, while the owner submits") {
    withScope { scope =>
      val kept = new ConcurrentLinkedQueue[(buffer: VulkanBuffer[Int], first: Int)]()
      val recorded = new ConcurrentLinkedQueue[VulkanCommandList]()
      val loading = new AtomicInteger(4)
      val loaders = for (t <- 0 until 4) yield new VulkanTestThread(s"loader $t")({
        val random = new Random(t)
        try {
          for (round <- 0 until 100) {
            val begun = Seq.fill(1 + random.nextInt(4)) {
              val count = if (random.nextInt(8) == 0) stagingBytes / 4 + random.nextInt(1000) else 1 + random.nextInt(200)
              val buffer = new VulkanBuffer[Int](s"test/loader $t/$round", count)
              (buffer = buffer, write = device.uploads.begin(buffer.all), first = random.nextInt())
            }
            for ((buffer, write, first) <- random.shuffle(begun)) {
              val isDropped = random.nextInt(4) == 0
              if (isDropped && random.nextBoolean()) buffer.close()
              for (i <- 0 until buffer.count) write.segment.set(ValueLayout.JAVA_INT, write.offset + 4L * i, first + i)
              if (isDropped && random.nextBoolean()) device.uploads.giveUp(write)
              else {
                val ticket = device.uploads.commit(write)
                if (random.nextInt(8) == 0) ticket.await()
              }
              if (isDropped) buffer.close() else kept.add((buffer, first))
            }
            val list = device.queue.record("test/recorded")(_.scope("empty")(()))
            if (random.nextBoolean()) recorded.add(list) else list.close()
          }
        } finally loading.decrementAndGet()
      })
      while (loading.get() > 0) {
        val list = recorded.poll()
        if (list == null) device.queue.flush() else device.queue.submit(list)
      }
      recorded.forEach(_.close())
      loaders.foreach(_.join())
      kept.forEach { made =>
        scope(made.buffer)
        assert(read(made.buffer.all) == Seq.tabulate(made.buffer.count)(i => made.first + i))
      }
      device.queue.flush()
      assert(device.lifetimes.waitingCount == 0 && device.lifetimes.oldest == null)
    }
  }

  deviceTest("an element that throws gives its staging back and leaves nothing to submit") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", stagingBytes / 4))
      device.queue.flush()
      val before = device.allocator.heaps.map(_.ownBytes).sum
      for (_ <- 0 until 10) {
        intercept[IllegalStateException] {
          device.uploads.write(buffer.all)(i => if (i == 500) throw new IllegalStateException("on purpose") else i)
        }
        assert(device.uploads.isEmpty && device.lifetimes.oldest == null)
      }
      assert(device.allocator.heaps.map(_.ownBytes).sum == before)
    }
  }

  deviceTest("a write larger than the staging gets memory of its own, given back after the copy") {
    withScope { scope =>
      val count = 3 * stagingBytes
      val buffer = scope(new VulkanBuffer[Int]("test/large", count))
      device.queue.flush()
      val before = device.allocator.heaps.map(_.ownBytes).sum
      device.uploads.write(buffer.all)(i => 7 * i)
      assert(device.allocator.heaps.map(_.ownBytes).sum >= before + 4 * count)
      assert(read(buffer.all) == Seq.tabulate(count)(i => 7 * i))
      device.queue.flush()
      assert(device.allocator.heaps.map(_.ownBytes).sum == before)
    }
  }

  deviceTest("a ring that is gone round many times, or is full of what the GPU has not read yet, loses nothing") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val size = 77
      val buffers = Seq.tabulate(200)(i => scope(new VulkanBuffer[Int](s"test/$i", size)))
      for ((buffer, k) <- buffers.zipWithIndex) {
        val ticket = device.uploads.write(buffer.all)(i => 1000 * k + i)
        if (k % 7 == 0) ticket.await()
      }
      for ((buffer, k) <- buffers.zipWithIndex) assert(read(buffer.all) == Seq.tabulate(size)(i => 1000 * k + i))

      gate.holding {
        for ((buffer, k) <- buffers.zipWithIndex) {
          device.uploads.write(buffer.all)(i => -1000 * k - i)
          if (k % 7 == 0) device.queue.flush()
        }
      }
      for ((buffer, k) <- buffers.zipWithIndex) assert(read(buffer.all) == Seq.tabulate(size)(i => -1000 * k - i))
    }
  }

  deviceTest("of writes into the same bytes the last one stays") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 10))
      for (round <- 1 to 150) {
        device.uploads.write(buffer.slice(round % 9, 2))(i => round * 10 + i)
      }
      val expected = new Array[Int](10)
      for (round <- 1 to 150; i <- 0 until 2) expected(round % 9 + i) = round * 10 + i
      assert(read(buffer.all) == expected.toSeq)
    }
  }

  deviceTest("an upload does not change what a list in flight reads") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val (before, after) = (scope(new VulkanReadback("test/before", 4)), scope(new VulkanReadback("test/after", 4)))
      device.uploads.write(buffer.all)(_ => 1)
      gate.holding {
        device.queue.run("test/first")(_.read(buffer.all, before))
        device.uploads.write(buffer.all)(_ => 2)
        device.queue.run("test/second")(_.read(buffer.all, after))
      }
      assert(ints(before.await()) == Seq(1) && ints(after.await()) == Seq(2))
    }
  }

  deviceTest("an upload waits for a list before it that reads the buffer by commands of its own") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val copy = scope(new VulkanBuffer[Int]("test/copy", 1))
      device.uploads.write(buffer.all)(_ => 1)
      gate.holding {
        device.queue.run("test/reads") { list =>
          Using.resource(MemoryStack.stackPush()) { stack =>
            vkCmdCopyBuffer(list.vk, buffer.raw.handle, copy.raw.handle, VkBufferCopy.calloc(1, stack).size(4))
          }
        }
        device.uploads.write(buffer.all)(_ => 2)
        device.queue.flush()
      }
      assert(read(buffer.all) == Seq(2) && read(copy.all) == Seq(1))
    }
  }

  deviceTest("a closed buffer is refused by its label, and the record counts what went up") {
    withScope { scope =>
      val closed = new VulkanBuffer[Int]("test/closed", 1)
      closed.close()
      val refused = intercept[IllegalStateException](device.uploads.write(closed.all)(_ => 1))
      assert(refused.getMessage == "an upload into test/closed, which is closed" && device.lifetimes.oldest == null)

      val buffer = scope(new VulkanBuffer[Int]("test/ints", 100))
      device.uploads.write(buffer.all)(i => i)
      device.uploads.write(buffer.slice(0, 5))(i => i)
      val list = device.uploads.take(next = new java.util.ArrayList).nn
      assert((list.record.kindOf(0), list.record.bytesOf(0), list.record.copiesOf(0)) == (VulkanRowKind.Uploads, 420L, 2L))
      assert(list.record.barriersOf(0) == 2, "one before the first copy, one before the copy over it")
      list.close()
    }
  }

  cardTest("a device whose staging cannot be made leaves nothing of itself") { card =>
    val instance = new VulkanInstance("no room", VulkanValidation.Core)
    val same = instance.devices.find(_.uuid.equals(card.uuid)).get
    val thrown = intercept[VulkanException](new VulkanDevice(instance, VulkanNeeds(stagingBytes = 1L << 50), same))
    assert(thrown.getMessage.startsWith("uploads/staging: a buffer of 1125899906842624 bytes was not made, vmaCreateBuffer: VK_ERROR_"))
    // the layer names a device that outlives its instance
    instance.close()
  }

  deviceTest("rectangles are written into a layer of an image and the rest of it stays, in one submit and in the next") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/parts", VulkanFormat.R32Float, 16, 8, layers = 2)))
      val expected = Array.tabulate(8, 16)((y, x) => 100f * y + x)

      def write(x: Int, y: Int, width: Int, height: Int, of: Float): Unit = {
        device.uploads.fillPart(image, x, y, width, height, layer = 1) { write =>
          for (i <- 0 until width * height) write.segment.set(ValueLayout.JAVA_FLOAT, write.offset + 4L * i, of + i)
        }
        for (i <- 0 until width * height) expected(y + i / width)(x + i % width) = of + i
      }

      def isAsExpected: Boolean = {
        val read = scope(new VulkanReadback("test/read", image.view(layers = 1 to 1).bytes))
        device.queue.run("test/read")(_.read(image.view(layers = 1 to 1), read))
        val floats = read.await()
        (for (y <- 0 until 8; x <- 0 until 16) yield floats.get(ValueLayout.JAVA_FLOAT, 4L * (16 * y + x)) == expected(y)(x)).forall(identity)
      }

      for (layer <- 0 until 2) device.uploads.fill(image, mip = 0, layer) { write =>
        for (i <- 0 until 128) write.segment.set(ValueLayout.JAVA_FLOAT, write.offset + 4L * i, 100f * (i / 16) + i % 16)
      }
      write(x = 3, y = 2, width = 5, height = 4, of = 1000)
      write(x = 6, y = 4, width = 10, height = 4, of = 2000)
      assert(isAsExpected)
      write(x = 0, y = 0, width = 16, height = 1, of = 3000)
      write(x = 15, y = 7, width = 1, height = 1, of = 4000)
      assert(isAsExpected)
    }
  }

  deviceTest("a rectangle that is not inside of an image is refused, and one of a compressed image") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/parts", VulkanFormat.Rgba8, 16, 8, mipLevels = 2)))
      for ((x, y, width, height) <- Seq((-1, 0, 4, 4), (0, 0, 9, 4), (5, 0, 4, 4), (0, 1, 4, 4), (0, 0, 0, 4), (0, 0, Int.MaxValue, 1))) {
        val refused = intercept[IllegalArgumentException](device.uploads.fillPart(image, x, y, width, height, mip = 1)(_ => ()))
        assert(refused.getMessage.contains(s"an upload of ${width}x$height texels to $x, $y of mip 1 of test/parts, which is 8x4 there"))
      }
      if (device.has(VulkanFeature.TextureCompressionBc)) {
        val blocks = scope(new VulkanImage(VulkanImageInfo("test/blocks", VulkanFormat.Bc7, 16, 16)))
        assert(intercept[IllegalArgumentException](device.uploads.fillPart(blocks, 0, 0, 4, 4)(_ => ())).getMessage.contains("test/blocks, whose format Bc7 is of blocks"))
      }
    }
  }
}
