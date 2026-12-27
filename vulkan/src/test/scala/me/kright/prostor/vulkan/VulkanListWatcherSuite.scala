package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.{ints, withScope}

import scala.collection.immutable.ArraySeq

class VulkanListWatcherSuite extends VulkanDeviceSuite {
  deviceTest("who watches a list hears once what became of it: a submit, a body that throws, a close without a submit, a refused submit") {
    withScope { scope =>
      val heard = new VulkanTestWatcher
      val ticket = device.queue.run("sent")(_.watch(heard))
      intercept[IllegalStateException](device.queue.run("broken") { list =>
        list.watch(heard)
        throw new IllegalStateException("broken")
      })
      val unwanted = device.queue.record("unwanted")(_.watch(heard))
      assert(heard.words.size == 2)
      unwanted.close()
      unwanted.close()

      val empty = scope(new VulkanImage(VulkanImageInfo("test/empty", VulkanFormat.Rgba8, 1, 1)))
      val readback = scope(new VulkanReadback("test/readback", 4))
      val refused = device.queue.record("refused") { list =>
        list.watch(heard)
        list.read(empty.whole, readback)
      }
      intercept[IllegalStateException](device.queue.submit(refused))
      assert(heard.words.size == 3)
      refused.close()

      ticket.await()
      for (_ <- 0 until 20) device.queue.run("later")(_ => ()).await()
      assert(heard.words == Seq(s"sent submitted with ${ticket.value}", "broken given up", "unwanted given up", "refused given up"))
      assert(intercept[IllegalStateException](unwanted.watch(heard)).getMessage.contains("nothing more is recorded into it"))
    }
  }

  deviceTest("a watcher that throws takes nothing from the others: all hear, the lists are done and hold nothing") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val readback = scope(new VulkanReadback("test/readback", 4))
      device.uploads.write(buffer.all)(_ => 7)
      val heard = new VulkanTestWatcher
      val first = device.queue.record("first") { list =>
        list.watch(new VulkanTestActor(_ => throw new IllegalStateException("of the first")))
        list.watch(new VulkanTestActor(_ => throw new IllegalStateException("of the second")))
      }
      val second = device.queue.record("second") { list =>
        list.watch(heard)
        list.read(buffer.all, readback)
      }
      val thrown = intercept[IllegalStateException](device.queue.submit(first, second))
      assert(thrown.getMessage == "of the first" && thrown.getSuppressed.map(_.getMessage).toSeq == Seq("of the second"))
      assert(ints(readback.await()) == Seq(7))

      val unwanted = device.queue.record("unwanted") { list =>
        list.watch(new VulkanTestActor(_ => throw new IllegalStateException("of the third")))
        list.watch(heard)
      }
      assert(intercept[IllegalStateException](unwanted.close()).getMessage == "of the third")
      assert(heard.words == Seq(s"second submitted with ${device.queue.timeline.last}", "unwanted given up"))
      assert(device.lifetimes.oldest == null)
    }
  }

  deviceTest("what a watcher throws when its list is given up does not hide why it was") {
    val thrown = intercept[IllegalStateException](device.queue.record("test/list") { list =>
      list.watch(new VulkanTestActor(_ => throw new IllegalStateException("of the watcher")))
      throw new IllegalStateException("of the body")
    })
    assert(thrown.getMessage == "of the body" && thrown.getSuppressed.map(_.getMessage).toSeq == Seq("of the watcher"))
    assert(device.lifetimes.oldest == null)
  }

  deviceTest("a watcher uploads in the submit it hears of: a later list of that submit that drops the image is before the upload") {
    withScope { scope =>
      val picture = scope(new VulkanImage(VulkanImageInfo("test/picture", VulkanFormat.Rgba8, 4, 4, target = true)))
      val texels = VulkanTestPictures.noise(picture.whole, seed = 1)
      val drops = new VulkanRenderPass("drops", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Discard, store = false)))
      val first = device.queue.record("first")(_.watch(new VulkanTestActor(_ => VulkanTestPictures.upload(picture.whole, texels))))
      val second = device.queue.record("second")(_.render(drops)(_ => ()))
      device.queue.submit(first, second)
      assert(VulkanTestPictures.isSame(VulkanTestPictures.read(picture.whole), texels))
    }
  }

  deviceTest("a watcher that submits is refused by name, and the submit it hears of goes on") {
    withScope { scope =>
      val heard = new VulkanTestWatcher
      val inner = device.queue.record("inner")(_ => ())
      val uses = Seq[() => Any](() => device.queue.submit(inner), () => device.queue.submit(Seq(inner)*), () => device.queue.flush(),
        () => device.queue.run("run")(_ => ()), () => VulkanTicket.done.await())
      for (use <- uses) {
        val first = device.queue.record("first")(_.watch(new VulkanTestActor(_ => use())))
        val second = device.queue.record("second")(_.watch(heard))
        val thrown = intercept[IllegalStateException](device.queue.submit(first, second))
        assert(thrown.getMessage == s"the queue of $device is used inside a submit, by a watcher of one of its lists")
        assert(thrown.getSuppressed.isEmpty)
      }
      assert(heard.words.size == uses.size)
      device.queue.submit(inner).await()
      assert(device.lifetimes.oldest == null)
    }
  }
}
