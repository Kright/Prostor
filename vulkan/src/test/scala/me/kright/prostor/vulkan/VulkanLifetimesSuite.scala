package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.mutable.ArrayBuffer

class VulkanLifetimesSuite extends VulkanDeviceSuite {
  private def named(freed: ArrayBuffer[String], name: String): AutoCloseable = () => freed += name

  test("what is closed is freed when all begun before the close is over, whatever is begun after it") {
    val lifetimes = new VulkanLifetimes("test")
    val freed = ArrayBuffer[String]()
    val (first, second, third) = (new VulkanLifespan, new VulkanLifespan, new VulkanLifespan)

    lifetimes.begin(first, "first", lifetimes.now)
    lifetimes.closeLater(named(freed, "a"))
    lifetimes.begin(second, "second", lifetimes.now)
    lifetimes.closeLater(named(freed, "b"))
    lifetimes.begin(third, "third", lifetimes.now)
    lifetimes.collect()
    assert(freed.isEmpty && lifetimes.waitingCount == 2 && lifetimes.oldest.nn == "first")

    lifetimes.end(second)
    lifetimes.collect()
    assert(freed.isEmpty)

    lifetimes.end(first)
    lifetimes.collect()
    assert(freed == Seq("a", "b") && lifetimes.oldest.nn == "third")

    lifetimes.end(third)
    assert(lifetimes.oldest == null)
    lifetimes.close()
  }

  test("a frame frees eight of what is due, or a sixteenth of more, in the order of closing") {
    val lifetimes = new VulkanLifetimes("test")
    val freed = ArrayBuffer[String]()
    for (i <- 0 until 1600) lifetimes.closeLater(named(freed, s"$i"))
    lifetimes.collectSome()
    assert(freed.size == 100)
    while (lifetimes.waitingCount > 40) lifetimes.collectSome()
    val before = freed.size
    lifetimes.collectSome()
    assert(freed.size == before + 8)
    lifetimes.collect()
    assert(freed == Seq.tabulate(1600)(_.toString))
    lifetimes.close()
  }

  test("one that throws when it is freed does not keep the others") {
    val lifetimes = new VulkanLifetimes("test")
    val freed = ArrayBuffer[String]()
    lifetimes.closeLater(() => throw new IllegalStateException("at fault"))
    lifetimes.closeLater(named(freed, "after"))
    assert(intercept[IllegalStateException](lifetimes.collect()).getMessage == "at fault")
    assert(freed == Seq("after"))
    lifetimes.close()
  }

  test("a close frees what waits and names the lists that go on") {
    val lifetimes = new VulkanLifetimes("test")
    val freed = ArrayBuffer[String]()
    lifetimes.begin(new VulkanLifespan, "forgotten", lifetimes.now)
    lifetimes.closeLater(named(freed, "a"))
    val leak = intercept[VulkanLeakException](lifetimes.close())
    assert(leak.getMessage == "test: 1 left open, 0 B\n  forgotten: a command list neither submitted nor closed")
    assert(freed == Seq("a"))
    assert(intercept[IllegalStateException](lifetimes.closeLater(named(freed, "late"))).getMessage == "the Vulkan device test is closed")
  }

  deviceTest("a resource is freed once, however often and from whatever thread it is closed") {
    val fence = new VulkanTestFence("test/fence")
    assert(device.lifetimes.live.map(_.label) == Seq("test/fence") && !fence.isClosed)
    val threads = Seq.fill(4)(new Thread(() => fence.close()))
    threads.foreach(_.start())
    threads.foreach(_.join())
    fence.close()
    assert(fence.isClosed && device.lifetimes.live.isEmpty && device.lifetimes.waitingCount == 1)
    device.lifetimes.collect()
    assert(device.lifetimes.waitingCount == 0)
  }

  deviceTest("a flush frees all that is due, with uploads to send or without") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/kept", 1))
      device.queue.flush().await()
      for (hasUpload <- Seq(false, true)) {
        for (i <- 0 until 40) new VulkanTestFence(s"test/fence $i").close()
        if (hasUpload) device.uploads.write(buffer.all)(_ => 1)
        device.queue.flush()
        assert(device.lifetimes.waitingCount == 0)
      }
    }
  }

  deviceTest("the number of changes stays while the same resources are alive, and grows with one made and one closed") {
    val before = device.lifetimes.changes
    device.queue.flush().await()
    assert(device.lifetimes.changes == before)
    val fence = new VulkanTestFence("test/fence")
    val made = device.lifetimes.changes
    fence.close()
    val closed = device.lifetimes.changes
    assert(before < made && made < closed)
    fence.close()
    device.queue.flush().await()
    assert(device.lifetimes.changes == closed)
  }

  deviceTest("a label that is not a path is refused") {
    for (label <- Seq("", "/a", "a//b", "a/")) {
      assert(intercept[IllegalArgumentException](new VulkanTestFence(label)).getMessage.contains(s"\"$label\""))
    }
  }
}
