package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import org.lwjgl.vulkan.VK10.vkCmdFillBuffer

class VulkanStampsSuite extends VulkanDeviceSuite {
  private val largeBytes = 32 * 1024 * 1024

  private def done(body: VulkanCommandList => Unit)(using VulkanDevice): VulkanRecord = {
    val list = device.queue.record("test/stamps")(body(_))
    device.queue.submit(list).await()
    list.record
  }

  private def rowsOf(record: VulkanRecord): Range = 0 until record.rowCount

  private def insideOf(record: VulkanRecord, parent: Int): Seq[Int] = rowsOf(record).filter(record.parentOf(_) == parent)

  test("the ticks between two stamps are counted in the valid bits, over the wrap of the counter too") {
    def ticks(begin: Long, end: Long, validBits: Int): Long = VulkanStamps.nsBetween(begin, end, validBits, periodNs = 1.0)

    assert(ticks(begin = 100, end = 142, validBits = 36) == 42)
    assert(ticks(begin = (1L << 36) - 10, end = 5, validBits = 36) == 15)
    assert(ticks(begin = 100 | (3L << 36), end = 142 | (9L << 36), validBits = 36) == 42)
    assert(ticks(begin = Long.MaxValue - 9, end = Long.MinValue + 5, validBits = 64) == 15)
    assert(ticks(begin = -10, end = 5, validBits = 64) == 15)
    assert(ticks(begin = 0, end = 1L << 40, validBits = 64) == 1L << 40)
  }

  test("ticks become nanoseconds by the period of the device") {
    assert(VulkanStamps.nsBetween(begin = 0, end = 100, validBits = 64, periodNs = 10.0) == 1000)
    assert(VulkanStamps.nsBetween(begin = (1L << 40) - 24, end = 24, validBits = 40, periodNs = 52.0833) == 2499)
  }

  deviceTest("the rows of a list that is done have the times of the GPU, and none before") {
    assume(device.has(VulkanFeature.Timestamps))
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val buffer = scope(new VulkanBuffer[Int]("test/ints", largeBytes / 4))
      val readback = scope(new VulkanReadback("test/readback", largeBytes))
      val list = device.queue.record("test/stamps") { list =>
        list.scope("empty")(())
        list.read(buffer.all, readback)
      }
      val record = list.record
      val ticket = gate.holding {
        val ticket = device.queue.submit(list)
        device.queue.flush()
        assert(rowsOf(record).map(record.gpuNsOf) == Seq(-1, -1))
        ticket
      }
      ticket.await()

      info(s"${device.physical.queueFamily.nn.timestampBits} valid bits, ${device.physical.timestampPeriodNs} ns a tick; " +
        s"nothing: ${record.gpuNsOf(0)} ns, a copy of 32 MB: ${record.gpuNsOf(1)} ns, ${record.cpuNsOf(1)} ns of the CPU")
      assert(record.gpuNsOf(0) >= 0 && record.gpuNsOf(1) > 100_000 && record.gpuNsOf(1) > record.gpuNsOf(0))
    }
  }

  deviceTest("a row ends when its commands are done, though nothing in it waits for them") {
    assume(device.has(VulkanFeature.Timestamps))
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", largeBytes / 4))
      val record = done { list =>
        list.scope("fill")(vkCmdFillBuffer(list.vk, buffer.raw.handle, 0, largeBytes, 0x12345678))
        list.scope("after")(())
      }
      info(s"32 MB filled: ${record.gpuNsOf(0)} ns, nothing after it: ${record.gpuNsOf(1)} ns")
      assert(record.gpuNsOf(0) > 10_000 && record.gpuNsOf(0) > record.gpuNsOf(1))
    }
  }

  deviceTest("the times of the rows inside add up to that of the row around them at most, with more rows than a pool holds") {
    assume(device.has(VulkanFeature.Timestamps))
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1024 * 1024))
      val readbacks = Seq.tabulate(2 * VulkanStamps.stampsPerPool)(i => scope(new VulkanReadback(s"test/readback $i", 64 * 1024)))
      for (_ <- 0 until 3) {
        val record = done { list =>
          list.scope("outer") {
            readbacks.grouped(8).foreach { group =>
              list.scope("group") {
                group.foreach(readback => list.read(buffer.slice(0, 16 * 1024), readback))
              }
            }
          }
          list.scope("after")(())
        }
        assert(record.rowCount > 2 * VulkanStamps.stampsPerPool)
        assert(rowsOf(record).forall(row => record.gpuNsOf(row) >= 0))
        assert(record.gpuNsOf(0) > 0)
        val resolution = device.physical.timestampPeriodNs.toDouble
        for (parent <- rowsOf(record)) {
          val children = insideOf(record, parent).map(record.gpuNsOf).sum
          assert(children <= record.gpuNsOf(parent) + resolution, s"inside the row $parent, ${record.labelOf(parent)}")
        }
      }
    }
  }

  deviceTest("a list used again has the times of its new rows only") {
    assume(device.has(VulkanFeature.Timestamps))
    val rows = VulkanStamps.stampsPerPool
    val list = device.queue.record("test/first")(list => for (_ <- 0 until rows) list.scope("row")(()))
    device.queue.submit(list).await()
    var again = device.queue.begin("test/again")
    while (again ne list) {
      again.close()
      again = device.queue.begin("test/again")
    }
    for (_ <- 0 until rows) again.scope("row")(())
    assert(rowsOf(again.record).forall(row => again.record.gpuNsOf(row) == -1))
    again.enterScope("left open")
    again.end()
    device.queue.submit(again).await()
    val record = again.record
    assert((0 until rows).forall(row => record.gpuNsOf(row) >= 0))
    assert(record.gpuNsOf(rows) == -1 && record.cpuNsOf(rows) == -1)
  }

  deviceTest("the uploads of a submit have the time of the GPU and none of the CPU") {
    assume(device.has(VulkanFeature.Timestamps))
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", largeBytes / 4))
      val written = device.uploads.write(buffer.all)(i => i)
      val uploads = device.uploads.take(next = new java.util.ArrayList).nn
      uploads.finish()
      assert(uploads.record.cpuNsOf(0) == -1)
      device.queue.submit(uploads).await()
      info(s"32 MB: ${uploads.record.gpuNsOf(0)} ns")
      assert(uploads.record.gpuNsOf(0) > 100_000 && uploads.record.kindOf(0) == VulkanRowKind.Uploads)
    }
  }

  cardTest("without timestamps the rows have the times of the CPU and none of the GPU, in the nodes too") { card =>
    val device = new VulkanDevice(card.instance, VulkanNeeds(without = Set(VulkanFeature.Timestamps)), card)
    val record = done(_.scope("outer")(Thread.sleep(1)))(using device)
    val nodes = new VulkanNodes
    nodes.add(record)
    device.close()
    card.instance.messages.throwKept()
    assert(record.cpuNsOf(0) >= 1_000_000 && record.gpuNsOf(0) == -1)
    assert(nodes.root.children.head.gpuNs == -1 && nodes.root.children.head.cpuNs == record.cpuNsOf(0))
  }

  deviceTest("a scope is not left after its list has ended") {
    val list = device.queue.begin("test/ended")
    list.enterScope("open")
    list.end()
    assert(intercept[IllegalStateException](list.leaveScope()).getMessage.startsWith("the list \"test/ended\" is Recorded"))
    list.close()
  }
}
