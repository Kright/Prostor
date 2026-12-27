package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.struct.GpuArray

import java.lang.foreign.{MemorySegment, ValueLayout}

class VulkanBufferSuite extends VulkanDeviceSuite {
  deviceTest("records go up and come back, a slice of them too") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[TestRecord]("test/records", 100))
      val readback = scope(new VulkanReadback("test/readback", buffer.all.bytes))
      device.uploads.write(buffer.all)(i => TestRecord(i.toFloat, 0.5f, i))
      device.uploads.write(buffer.slice(10, 5))(i => TestRecord(-1f, i.toFloat, 1000 + i))
      device.queue.run("test/read")(_.read(buffer.all, readback))

      val records = GpuArray[TestRecord](readback.await())
      for (i <- 0 until 100) {
        val expected = if (i >= 10 && i < 15) TestRecord(-1f, (i - 10).toFloat, 1000 + i - 10) else TestRecord(i.toFloat, 0.5f, i)
        assert(records(i) == expected)
      }
    }
  }

  deviceTest("indices of 16 and of 32 bits go up and come back") {
    withScope { scope =>
      val short = scope(new VulkanIndexBuffer("test/short", VulkanIndexType.UInt16, 6))
      val wide = scope(new VulkanIndexBuffer("test/wide", VulkanIndexType.UInt32, 3))
      device.uploads.write(short.all)(Array(0, 1, 2, 2, 1, 65535))
      device.uploads.write(wide.all)(Array(7, 65536, -1))
      assert(read(short.all) == Seq(0 | 1 << 16, 2 | 2 << 16, 1 | 65535 << 16))
      assert(read(wide.all) == Seq(7, 65536, -1))
    }
  }

  deviceTest("an index too large for 16 bits is refused and nothing is left of the write") {
    withScope { scope =>
      val indices = scope(new VulkanIndexBuffer("test/short", VulkanIndexType.UInt16, 2))
      val thrown = intercept[IllegalArgumentException](device.uploads.write(indices.all)(Array(1, 65536)))
      assert(thrown.getMessage == "the index 65536 does not fit in UInt16")
      assert(device.uploads.isEmpty && device.lifetimes.oldest == null)
    }
  }

  deviceTest("bytes go up as they are") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 4))
      device.uploads.writeBytes(buffer.all)(_.copyFrom(MemorySegment.ofArray(Array(1, 2, 3, 4))))
      device.uploads.writeBytes(buffer.slice(1, 2)) { segment =>
        assert(segment.byteSize == 8)
        segment.set(ValueLayout.JAVA_INT, 0, 20)
        segment.set(ValueLayout.JAVA_INT, 4, 30)
      }
      assert(read(buffer.all) == Seq(1, 20, 30, 4))
    }
  }

  deviceTest("only what the CPU writes or reads is mapped, and the mapping ends with the memory: an access after it throws") {
    val gpu = new VulkanBuffer[Int]("test/gpu", 4)
    val written = new VulkanBuffer[Int]("test/written", 4, VulkanMemory.CpuWrite)
    assert(gpu.mapped == null)
    val segment = written.mapped.nn
    for (i <- 0 until 4) segment.setAtIndex(ValueLayout.JAVA_INT, i, 10 * i)
    assert(segment.byteSize == 16 && read(written.all) == Seq(0, 10, 20, 30))

    gpu.close()
    written.close()
    segment.setAtIndex(ValueLayout.JAVA_INT, 0, 1)
    device.queue.flush()
    intercept[IllegalStateException](segment.getAtIndex(ValueLayout.JAVA_INT, 0))
  }

  deviceTest("a closed readback gives no memory that is freed") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 4))
      val readback = new VulkanReadback("test/readback", buffer.all.bytes)
      device.uploads.write(buffer.all)(i => 10 * i)
      device.queue.run("test/read")(_.read(buffer.all, readback))
      assert(ints(readback.await()) == Seq(0, 10, 20, 30))
      readback.close()
      device.queue.flush()
      intercept[IllegalStateException](readback.ready)
      intercept[IllegalStateException](readback.await())
    }
  }

  deviceTest("each buffer has its address, and the memory is counted") {
    val before = device.allocator.heaps.map(_.ownBytes).sum
    val buffers = Seq.tabulate(3)(i => new VulkanBuffer[TestRecord](s"test/$i", 1000))
    assert(buffers.map(_.address.bits).toSet.size == 3 && buffers.forall(buffer => buffer.address.bits != 0L && buffer.address.bits == buffer.output.bits))
    assert(device.allocator.heaps.map(_.ownBytes).sum == before + buffers.map(_.allocatedBytes).sum)
    assert(buffers.head.shape == "1000 of TestRecord, 12 bytes each, Gpu")

    buffers.foreach(_.close())
    device.queue.flush()
    assert(device.allocator.heaps.map(_.ownBytes).sum == before)
  }

  deviceTest("the heaps tell what others have taken since, not what the first question has found") {
    assume(device.has(VulkanFeature.MemoryBudget), "no VK_EXT_memory_budget here")
    assume(!device.physical.driver.startsWith("llvmpipe"), "its memory is counted when somebody writes there")
    def usedBytes: Long = device.allocator.heaps.filter(_.deviceLocal).map(_.usedBytes).sum
    val bytes = 256 << 20
    val before = usedBytes
    withScope { scope =>
      val another = scope(new VulkanDevice(device.instance, on = device.physical))
      scope(new VulkanBuffer[Int]("test/of_another", bytes / 4)(using summon, another))
      val taken = usedBytes - before
      info(s"$taken bytes more")
      // less than all: the driver may give what it has kept of others
      assert(taken >= bytes / 2)
    }
  }

  deviceTest("what does not fit is refused by the label") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 10))
      for ((first, count) <- Seq((0, 11), (10, 1), (-1, 2), (3, 0), (1, Int.MaxValue))) {
        val refused = intercept[IllegalArgumentException](buffer.slice(first, count))
        assert(refused.getMessage.contains(s"$count elements from $first of test/ints, which has 10"))
      }
      assert(intercept[IllegalArgumentException](new VulkanBuffer[Int]("test/none", 0)).getMessage.contains("test/none: a buffer of 0 elements"))
    }
  }
}
