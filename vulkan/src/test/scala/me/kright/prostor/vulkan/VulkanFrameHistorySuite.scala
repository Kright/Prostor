package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestRecords.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class VulkanFrameHistorySuite extends AnyFunSuite {
  private def labelsByFrame(history: VulkanFrameHistory): Seq[(Long, Seq[String])] = {
    (0 until history.length).map(i => (history(i).number, labelsOf(history(i).record)))
  }

  private def end(history: VulkanFrameHistory, ticket: Long, beginNs: Long = System.nanoTime(), awaitNs: Long = 0): Unit = {
    history.end(VulkanTicket(ticket), beginNs, awaitNs)
  }

  test("a frame has the rows of all lists since the frame before, each inside the row it was inside of") {
    val history = new VulkanFrameHistory(capacity = 4)
    history.add(nested("a", "b"), VulkanTicket(1))
    history.add(nested("c"), VulkanTicket(2))
    end(history, ticket = 2)
    history.add(nested("d"), VulkanTicket(3))
    assert(history.completed == null && history.length == 0)
    history.advance(VulkanTicket(2))

    val frame = history.completed.nn
    assert(labelsOf(frame.record) == Seq("a", "in a", "b", "in b", "c", "in c"))
    assert(parentsOf(frame.record) == Seq(-1, 0, -1, 2, -1, 4))
    assert(frame.number == 1 && frame.listCount == 2 && frame.gpuNs == 30)
  }

  test("a frame is not completed before its last submit is done, and one that has not ended never is") {
    val history = new VulkanFrameHistory(capacity = 4)
    history.add(nested("a"), VulkanTicket(1))
    end(history, ticket = 3)
    history.advance(VulkanTicket(2))
    assert(history.completed == null)
    history.add(nested("b"), VulkanTicket(3))
    history.advance(VulkanTicket(3))
    assert(history.completed.nn.number == 1)
    history.advance(VulkanTicket(9))
    assert(history.length == 1)
  }

  test("the times of a frame: from the one before, in the wait, in its own call") {
    val history = new VulkanFrameHistory(capacity = 4)
    val now = System.nanoTime()
    end(history, ticket = 1, beginNs = now - 20_000_000, awaitNs = 5)
    end(history, ticket = 2, beginNs = now - 3_000_000, awaitNs = 7)
    history.advance(VulkanTicket(2))
    assert(Seq(history(0), history(1)).map(_.periodNs) == Seq(VulkanRecord.unknown, 17_000_000))
    assert(Seq(history(0), history(1)).map(_.awaitNs) == Seq(5, 7))
    assert(history(1).cpuBeginNs == now - 3_000_000 && history(1).cpuNs >= 3_000_000 && history(1).cpuNs < history(0).cpuNs)
  }

  test("the time of the GPU of a frame is unknown if that of a row inside no other is") {
    val history = new VulkanFrameHistory(capacity = 4)
    for ((outer, inner, i) <- Seq((8L, VulkanRecord.unknown, 1), (VulkanRecord.unknown, 3L, 2))) {
      val record = nested("known")
      scope(record, "outer", outer)(scope(record, "inner", inner)(()))
      history.add(record, VulkanTicket(i))
      end(history, ticket = i)
    }
    history.advance(VulkanTicket(2))
    assert(Seq(history(0), history(1)).map(_.gpuNs) == Seq(18, VulkanRecord.unknown))
  }

  test("the times by paths are of the frames kept, those forgotten are not in them") {
    val history = new VulkanFrameHistory(capacity = 2)
    for (i <- 1 to 5) {
      history.add(if (i <= 3) nested("early", "always") else nested("always", "always"), VulkanTicket(i))
      end(history, ticket = i)
    }
    history.advance(VulkanTicket(4))
    val both = history.timings.root.children
    assert(both.map(node => (node.path, node.rowCount, node.gpuNs)) == Seq(("early", 1, 10), ("always", 3, 30)))
    assert(both.last.children.map(node => (node.path, node.gpuNs)) == Seq(("always/in always", 12)))
    history.advance(VulkanTicket(5))
    assert(history.timings.root.children.map(node => (node.path, node.rowCount)) == Seq(("early", 0), ("always", 4)))
  }

  test("the ticket of the frame before is known for frames in flight and is done for those forgotten") {
    val history = new VulkanFrameHistory(capacity = 1)
    for (i <- 1 to 5) end(history, ticket = i * 10)
    assert(Seq(1, 4, 5, 6).map(history.ticketBefore) == Seq(VulkanTicket(50), VulkanTicket(20), VulkanTicket(10), VulkanTicket.done))
    history.advance(VulkanTicket(50))
    assert(Seq(1, 2).map(history.ticketBefore) == Seq(VulkanTicket(50), VulkanTicket.done))
  }

  test("random submits, any number of frames in flight: the last frames that are done, with their rows") {
    val random = new Random(7)
    for (capacity <- Seq(1, 2, 5)) {
      val history = new VulkanFrameHistory(capacity)
      val submits = ArrayBuffer[Seq[VulkanRecord]]()
      val ends = ArrayBuffer[Int]()
      var done = 0
      for (step <- 0 until 2000) {
        random.nextInt(3) match {
          case 0 => submits += Seq.tabulate(random.nextInt(3))(i => nested(Seq.fill(random.nextInt(12))(s"$step $i")*))
          case 1 if submits.length > ends.lastOption.getOrElse(0) =>
            ends += submits.length
            end(history, ticket = submits.length)
            history.advance(VulkanTicket(done))
          case _ =>
            val next = done + random.nextInt(submits.length - done + 1)
            for (i <- done until next; record <- submits(i)) history.add(record, VulkanTicket(i + 1))
            done = next
            history.advance(VulkanTicket(done))
        }
        val first = (0 +: ends).zip(ends).zipWithIndex
        val expected = first.filter { case ((_, last), _) => last <= done }.takeRight(capacity).map { case ((from, until), i) =>
          (i + 1L, submits.slice(from, until).flatten.flatMap(labelsOf).toSeq)
        }.toSeq
        assert(labelsByFrame(history) == expected)
      }
      assert(ends.length > 300)
    }
  }
}
