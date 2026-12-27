package me.kright.prostor.engine

import me.kright.prostor.vulkan.*

import scala.collection.mutable.ArrayBuffer
import scala.util.Using

class MemoryWatchSuite extends ProstorAppTests {
  cardTest("a program whose things find no room on the card is told once, with what takes the most; one with room for all is told nothing") { card =>
    val told = ArrayBuffer[String]()
    Using.resource(new ProstorApp("Drive", 160, 90, new HeadlessRun(Int.MaxValue), needs = VulkanNeeds(stagingBytes = 1 << 20, heapBytes = 64L << 20),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null, tell = told += _)) { app =>
      import app.given
      def bringStreet(number: Int): Unit = app.scope(new VulkanBuffer[Int](s"streets/$number", count = 1 << 20))

      for (number <- 0 until 3) bringStreet(number)
      emptyTurn(app)
      emptyTurn(app)
      assert(told.isEmpty)

      if (card.discrete) {
        var count = 3
        while (app.device.allocator.strayedBytes == 0) {
          bringStreet(count)
          count += 1
        }
        emptyTurn(app)
        assert(told.size == 1 && told.head.startsWith(s"Drive: there is no room on the card for ${sizeText(4L << 20)} of buffers"), told)
        assert(told.head.contains(s"most of what there is: `streets` ${sizeText(count * (4L << 20))}"), told)
        bringStreet(count)
        emptyTurn(app)
        assert(told.size == 1, told)
      }
    }
  }
}
