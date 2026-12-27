package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*

import java.lang.foreign.{MemorySegment, ValueLayout}

class VulkanBufferCopySuite extends VulkanDeviceSuite {
  deviceTest("parts of buffers are copied into others and into the same buffer, one after another; indices too") {
    withScope { scope =>
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 10))
      val others = scope(new VulkanBuffer[Int]("test/others", 6))
      val indices = scope(new VulkanIndexBuffer("test/indices", VulkanIndexType.UInt16, 8))
      device.uploads.write(numbers.all)(i => i)
      device.uploads.write(indices.all)(i => i)
      val list = device.queue.record("test/copies") { list =>
        list.copy(numbers.slice(0, 3), numbers.slice(5, 3))
        list.copy(numbers.slice(5, 3), others.slice(1, 3))
        list.copy(numbers.slice(3, 1), numbers.slice(4, 1))
        list.copy(others.slice(1, 2), numbers.slice(0, 2))
        list.copy(numbers.slice(8, 2), others.slice(4, 2))
        list.copy(others.slice(0, 1), numbers.slice(9, 1))
        list.copy(indices.slice(0, 2), indices.slice(6, 2))
      }
      val record = list.record
      assert(record.rowCount == 7 && record.kindOf(1) == VulkanRowKind.Copy && record.labelOf(1) == "test/others" && record.bytesOf(1) == 12)
      device.uploads.write(others.all)(i => 100 + i)
      device.queue.submit(list)
      assert(read(numbers.all) == Seq(0, 1, 2, 3, 3, 0, 1, 2, 8, 100))
      assert(read(others.all) == Seq(100, 0, 1, 2, 8, 9))
      assert(read(indices.all) == Seq(0 | 1 << 16, 2 | 3 << 16, 4 | 5 << 16, 0 | 1 << 16))
    }
  }

  deviceTest("bytes of the CPU go into a buffer in their turn: a list before reads what was there, and they may change at once") {
    withScope { scope =>
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 6))
      val seen = scope(new VulkanBuffer[Int]("test/seen", 8))
      val bytes = MemorySegment.ofArray(new Array[Int](2))

      def pair(first: Int): MemorySegment = {
        bytes.setAtIndex(ValueLayout.JAVA_INT, 0, first)
        bytes.setAtIndex(ValueLayout.JAVA_INT, 1, first + 1)
        bytes
      }

      device.uploads.write(numbers.all)(i => i)
      val lists = Seq(10, 20).zipWithIndex.map { (first, i) =>
        device.queue.record(s"test/$first") { list =>
          list.copy(numbers.slice(1, 2), seen.slice(4 * i, 2))
          list.copy(pair(first), numbers, 1)
          list.copy(numbers.slice(1, 2), seen.slice(4 * i + 2, 2))
          list.copy(pair(first + 5), numbers, 2)
        }
      }
      pair(-1)
      device.queue.submit(lists*)
      assert(read(seen.all) == Seq(1, 2, 10, 11, 10, 15, 20, 21))
      assert(read(numbers.all) == Seq(0, 20, 25, 26, 4, 5))
      val list = device.queue.begin("test/list")
      for (first <- Seq(-1, 5)) {
        assert(intercept[IllegalArgumentException](list.copy(pair(0), numbers, first)).getMessage ==
          s"8 bytes are copied to element $first of test/numbers, which has 6 of 4 bytes")
      }
      list.close()
    }
  }

  deviceTest("bytes of the CPU go into a buffer of indices in their turn, by whole words of whatever width its indices have") {
    withScope { scope =>
      val indices = scope(new VulkanIndexBuffer("test/indices", VulkanIndexType.UInt16, 8))
      val seen = scope(new VulkanIndexBuffer("test/seen", VulkanIndexType.UInt16, 8))
      device.uploads.write(indices.all)(i => i)
      device.queue.run("test/words") { list =>
        list.copy(indices.all, seen.all)
        list.copyBytes(MemorySegment.ofArray(Array(70, 71)), indices, firstByte = 4)
      }.await()
      assert(read(seen.all) == Seq(0 | 1 << 16, 2 | 3 << 16, 4 | 5 << 16, 6 | 7 << 16))
      assert(read(indices.all) == Seq(0 | 1 << 16, 70, 71, 6 | 7 << 16))
      val list = device.queue.begin("test/list")
      for (firstByte <- Seq(-4L, 2L, 12L)) {
        assert(intercept[IllegalArgumentException](list.copyBytes(MemorySegment.ofArray(Array(1, 2)), indices, firstByte)).getMessage ==
          s"8 bytes are copied to byte $firstByte of test/indices, which has 16: whole words within it are copied")
      }
      list.close()
    }
  }

  deviceTest("what a list was given for itself is copied into a buffer too, the last of it alone") {
    withScope { scope =>
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 6))
      device.uploads.write(numbers.all)(i => i)
      device.queue.run("test/taken") { list =>
        val before = list.write(2)(i => 90 + i).bits
        val taken = list.write(3)(i => 10 + i).bits
        list.copyTaken(taken, numbers, first = 2)
        assert(intercept[IllegalArgumentException](list.copyTaken(before, numbers, first = 0)).getMessage.nn
          .startsWith("the list \"test/taken\" copies into test/numbers what was not taken last"))
        for (first <- Seq(-1, 4)) {
          assert(intercept[IllegalArgumentException](list.copyTaken(taken, numbers, first)).getMessage ==
            s"12 bytes are copied to element $first of test/numbers, which has 6 of 4 bytes")
        }
      }.await()
      assert(read(numbers.all) == Seq(0, 1, 10, 11, 12, 5))
    }
  }

  deviceTest("elements are cleared in their turn, and none outside of the buffer") {
    withScope { scope =>
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 6))
      val seen = scope(new VulkanBuffer[Int]("test/seen", 6))
      device.uploads.write(numbers.all)(i => i + 1)
      device.queue.run("test/clear") { list =>
        list.copy(numbers.all, seen.all)
        list.clear(numbers, first = 1, count = 3)
        list.copy(numbers.slice(3, 2), seen.slice(0, 2))
        list.clear(numbers, first = 5, count = 1)
      }
      assert(read(seen.all) == Seq(0, 5, 3, 4, 5, 6))
      assert(read(numbers.all) == Seq(1, 0, 0, 0, 5, 0))
      val list = device.queue.begin("test/list")
      for ((first, count) <- Seq((-1, 2), (5, 2), (2, 0))) {
        assert(intercept[IllegalArgumentException](list.clear(numbers, first, count)).getMessage ==
          s"$count elements from $first of test/numbers are cleared, which has 6")
      }
      list.close()
    }
  }

  deviceTest("a copy of another length, over itself, or of a closed buffer is refused by the labels") {
    withScope { scope =>
      val a = scope(new VulkanBuffer[Int]("test/a", 8))
      val b = scope(new VulkanBuffer[Int]("test/b", 8))
      val closed = new VulkanBuffer[Int]("test/closed", 8)
      closed.close()
      val list = device.queue.begin("test/list")
      def refused(from: VulkanBufferPart, to: VulkanBufferPart): String = intercept[IllegalArgumentException](list.copy(from, to)).getMessage.nn
      assert(refused(a.all, b.slice(0, 4)) == "32 bytes of test/a are copied into 16 of test/b")
      assert(refused(a.slice(0, 3), a.slice(2, 3)) == "12 bytes of test/a from 0 are copied to 8, over themselves")
      assert(refused(a.slice(2, 3), a.slice(0, 3)) == "12 bytes of test/a from 8 are copied to 0, over themselves")
      for ((from, to) <- Seq((closed, a), (a, closed))) {
        assert(intercept[IllegalStateException](list.copy(from.all, to.all)).getMessage == "the list \"test/list\" uses test/closed, which is closed")
      }
      list.close()
    }
  }
}
