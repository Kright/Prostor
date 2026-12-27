package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.VulkanTestFaults.failing
import me.kright.prostor.vulkan.VulkanTestPictures.{isSame, noise, upload}
import org.lwjgl.vulkan.VK10.{VK_ERROR_OUT_OF_DEVICE_MEMORY, VK_ERROR_OUT_OF_HOST_MEMORY}

import java.lang.foreign.ValueLayout

/** errors of Vulkan half way through something, and the use of a device after its close; each has a device of its own */
class VulkanFaultsSuite extends VulkanDeviceSuite {
  private def ownDeviceTest(name: String)(body: VulkanDevice ?=> Unit): Unit = cardTest(name) { card =>
    val device = new VulkanDevice(card.instance, on = card)
    try body(using device) finally device.close()
  }

  ownDeviceTest("a refused submit is told to the loader that waits on another thread, at once and by its cause") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val written = device.uploads.write(buffer.all)(_ => 1)
      val loader = new VulkanTestThread("a loader")({
        val thrown = intercept[VulkanException](written.await())
        assert(thrown.getMessage.contains("vkQueueSubmit2: VK_ERROR_OUT_OF_DEVICE_MEMORY"))
      })
      while (!loader.thread.getStackTrace.exists(_.getMethodName.contains("vkWaitSemaphores"))) Thread.onSpinWait()
      val refused = intercept[VulkanException](failing(device, "vkQueueSubmit2", VK_ERROR_OUT_OF_DEVICE_MEMORY)(device.queue.flush()))
      assert(refused.getMessage == "vkQueueSubmit2: VK_ERROR_OUT_OF_DEVICE_MEMORY")
      val begun = System.nanoTime()
      loader.join()
      assert(System.nanoTime() - begun < 1_000_000_000L)
    }
  }

  ownDeviceTest("after a refused submit nothing more is sent, for nobody could tell when it is done") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      intercept[VulkanException](failing(device, "vkQueueSubmit2", VK_ERROR_OUT_OF_DEVICE_MEMORY)(device.queue.run("test/refused")(_ => ())))
      gate.holding {
        for (i <- 0 until 3) {
          val thrown = intercept[VulkanException](device.queue.run(s"test/$i")(_ => ()))
          assert(thrown.getMessage.contains("vkQueueSubmit2: VK_ERROR_OUT_OF_DEVICE_MEMORY"))
        }
      }
      assert(device.lifetimes.oldest == null)
    }
  }

  ownDeviceTest("uploads whose list cannot be ended are never taken for done by a wait") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val written = device.uploads.write(buffer.all)(_ => 1)
      intercept[VulkanException](failing(device, "vkEndCommandBuffer", VK_ERROR_OUT_OF_HOST_MEMORY)(device.queue.flush()))
      val thrown = intercept[VulkanException](written.await())
      assert(thrown.getMessage.contains("vkEndCommandBuffer: VK_ERROR_OUT_OF_HOST_MEMORY"))
    }
  }

  ownDeviceTest("a refused frame with a picture, transient memory and a watcher: all of it is over, a wait tells the cause, the close frees") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      val heard = new VulkanTestWatcher
      val picture = scope(new VulkanImage(VulkanImageInfo("test/picture", VulkanFormat.Rgba8, 4, 4)))
      upload(picture.whole, noise(picture.whole, seed = 1))
      val readback = scope(new VulkanReadback("test/readback", picture.whole.bytes))
      intercept[VulkanException](failing(device, "vkQueueSubmit2", VK_ERROR_OUT_OF_DEVICE_MEMORY)(frames.frame { list =>
        list.watch(heard)
        list.write(TestRecord(1f, 2f, 3))
        list.read(picture.whole, readback)
      }))
      for (use <- Seq[() => Any](() => readback.await(), () => frames.await(), () => frames.frame(_ => ()))) {
        assert(intercept[VulkanException](use()).getMessage.contains("vkQueueSubmit2: VK_ERROR_OUT_OF_DEVICE_MEMORY"))
      }
      assert(heard.words == Seq("frame submitted with 1"))
      assert(device.lifetimes.oldest == null)
    }
  }

  ownDeviceTest("a submit that cannot begin the next list of uploads changes nothing: it may be tried again") {
    withScope { scope =>
      val first = scope(new VulkanBuffer[Int]("test/first", 1))
      val second = scope(new VulkanBuffer[Int]("test/second", 1))
      val picture = scope(new VulkanImage(VulkanImageInfo("test/picture", VulkanFormat.Rgba8, 4, 4)))
      val texels = noise(picture.whole, seed = 1)
      upload(picture.whole, texels)
      val written = device.uploads.write(first.all)(_ => 1)
      val write = device.uploads.begin(second.all)
      failing(device, "vkBeginCommandBuffer", VK_ERROR_OUT_OF_HOST_MEMORY)(intercept[VulkanException](device.queue.flush()))
      assert(!written.isDone)

      write.segment.set(ValueLayout.JAVA_INT, write.offset, 2)
      device.uploads.commit(write).await()
      assert(read(first.all) == Seq(1) && read(second.all) == Seq(2) && isSame(VulkanTestPictures.read(picture.whole), texels) && written.isDone)
      assert(device.lifetimes.oldest == null)
    }
  }

  ownDeviceTest("`run` gives its list up when the submit throws before it has sent anything") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val readback = scope(new VulkanReadback("test/readback", 4))
      val used = Seq.fill(2)(device.queue.begin("test/used"))
      used.foreach(_.close())
      device.uploads.write(buffer.all)(_ => 5)
      val write = device.uploads.begin(buffer.all)
      // the uploads and the run take both lists there are, the uploads after them need a third
      intercept[VulkanException] {
        failing(device, "vkCreateCommandPool", VK_ERROR_OUT_OF_HOST_MEMORY)(device.queue.run("test/run")(_.read(buffer.all, readback)))
      }
      device.uploads.giveUp(write)
      assert(device.lifetimes.oldest.nn == "uploads")
      device.queue.run("test/again")(_.read(buffer.all, readback))
      assert(ints(readback.await()) == Seq(5))
    }
  }

  ownDeviceTest("a list that cannot begin holds nothing and is used again") {
    val before = device.queue.begin("test/before")
    before.close()
    failing(device, "vkBeginCommandBuffer", VK_ERROR_OUT_OF_HOST_MEMORY)(intercept[VulkanException](device.queue.begin("test/fails")))
    assert(device.lifetimes.oldest == null)
    val after = device.queue.begin("test/after")
    assert(after eq before)
    after.close()
  }

  ownDeviceTest("uploads that cannot begin their row hold nothing, and the next upload begins again") {
    assume(device.has(VulkanFeature.Timestamps), "a row makes nothing without timestamps")
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      failing(device, "vkCreateQueryPool", VK_ERROR_OUT_OF_HOST_MEMORY)(intercept[VulkanException](device.uploads.write(buffer.all)(_ => 1)))
      assert(device.lifetimes.oldest == null)
      device.uploads.write(buffer.all)(_ => 2)
      assert(read(buffer.all) == Seq(2))
    }
  }

  ownDeviceTest("a list whose times cannot be read is given back all the same") {
    assume(device.has(VulkanFeature.Timestamps), "nothing is read without timestamps")
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val ticket = gate.holding(device.queue.run("test/list")(_.scope("row")(())))
      failing(device, "vkGetQueryPoolResults", VK_ERROR_OUT_OF_HOST_MEMORY)(intercept[VulkanException](ticket.await()))
      assert(device.lifetimes.oldest == null)
      device.queue.run("test/after")(_ => ()).await()
    }
  }

  cardTest("a closed device refuses lists, uploads and waits by name") { card =>
    given device: VulkanDevice = new VulkanDevice(card.instance, on = card)
    val buffer = new VulkanBuffer[Int]("test/ints", 1)
    val empty = device.queue.submit()
    val dropped = device.uploads.write(buffer.all)(_ => 1)
    val picture = new VulkanImage(VulkanImageInfo("test/picture", VulkanFormat.Rgba8, 4, 4))
    val filling = device.uploads.begin(buffer.all)
    val drawing = device.uploads.begin(picture, mip = 0, layer = 0)
    buffer.close()
    picture.close()
    val unfinished = intercept[IllegalStateException](device.close())
    assert(unfinished.getMessage == s"$card is closed while uploads are being written: test/ints, test/picture")

    val closed = s"the Vulkan device $card is closed"
    assert(empty.isDone && dropped.isDone)
    for (use <- Seq[() => Any](
      () => dropped.await(),
      () => device.queue.record("test/late")(_ => ()),
      () => device.queue.run("test/late")(_ => ()),
      () => device.uploads.write(buffer.all)(_ => 1),
      () => device.uploads.commit(filling),
      () => device.uploads.commit(drawing),
      () => new VulkanImage(picture.info))) {
      assert(intercept[IllegalStateException](use()).getMessage == closed)
    }
  }
}
