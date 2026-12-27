package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.VulkanTestPictures.{bytes, isSame, noise, upload}
import org.lwjgl.vulkan.VK10.VK_TIMEOUT

import java.lang.foreign.ValueLayout
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{CountDownLatch, CyclicBarrier}
import scala.collection.immutable.ArraySeq

class VulkanQueueSuite extends VulkanDeviceSuite {
  deviceTest("a buffer closed inside a list that is in flight outlives the list") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val readback = scope(new VulkanReadback("test/readback", 40))
      val buffer = new VulkanBuffer[Int]("test/closed inside", 10)
      device.uploads.write(buffer.all)(i => i * i)
      val ticket = gate.holding {
        val ticket = device.queue.run("test/in flight") { list =>
          list.read(buffer.all, readback)
          buffer.close()
        }
        device.queue.flush()
        assert(!ticket.isDone && readback.ready == null)
        assert(device.lifetimes.waitingCount == 1)
        // it holds what was closed after it began, though it has nothing to do with it
        new VulkanTestFence("test/closed later").close()
        device.queue.flush()
        assert(device.lifetimes.waitingCount == 2)
        ticket
      }

      ticket.await()
      assert(ticket.isDone && device.lifetimes.waitingCount == 0)
      assert(ints(readback.ready.nn) == Seq.tabulate(10)(i => i * i))
    }
  }

  deviceTest("a body that throws drops its list: nothing is submitted, the uploads wait for the next submit") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 3))
      val readback = scope(new VulkanReadback("test/readback", 12))
      val written = device.uploads.write(buffer.all)(i => i + 1)
      val before = device.queue.timeline.last
      val thrown = intercept[IllegalStateException] {
        device.queue.run("test/throws") { list =>
          list.scope("inside") {
            list.read(buffer.all, readback)
            throw new IllegalStateException("on purpose")
          }
        }
      }
      assert(thrown.getMessage == "on purpose" && device.queue.timeline.last == before)
      assert(!written.isDone && !device.uploads.isEmpty)

      device.queue.run("test/next")(_.read(buffer.all, readback))
      assert(ints(readback.await()) == Seq(1, 2, 3) && written.isDone)
    }
  }

  deviceTest("lists of two threads are submitted together, in the order given") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 2))
      val readbacks = Seq.tabulate(2)(i => scope(new VulkanReadback(s"test/readback $i", 4)))
      val lists = new Array[VulkanCommandList](2)
      val threads = for (i <- 0 until 2) yield new VulkanTestThread(s"recorder $i")({
        lists(i) = device.queue.record(s"test/$i")(_.read(buffer.slice(i, 1), readbacks(i)))
      })
      threads.foreach(_.join())
      device.uploads.write(buffer.all)(i => 5 + i)
      val ticket = device.queue.submit(lists(1), lists(0))
      assert(readbacks.map(readback => ints(readback.await())) == Seq(Seq(5), Seq(6)) && ticket.isDone)
    }
  }

  deviceTest("a submit takes more lists than there was room for") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 50))
      val readbacks = Seq.tabulate(50)(i => scope(new VulkanReadback(s"test/readback $i", 4)))
      device.uploads.write(buffer.all)(i => i)
      val lists = readbacks.zipWithIndex.map((readback, i) => device.queue.record(s"test/$i")(_.read(buffer.slice(i, 1), readback)))
      device.queue.submit(lists*).await()
      assert(readbacks.flatMap(readback => ints(readback.ready.nn)) == Seq.tabulate(50)(i => i))
    }
  }

  deviceTest("a list recorded and not submitted holds what is closed after its beginning, and is named") {
    withScope { scope =>
      val readback = scope(new VulkanReadback("test/readback", 8))
      val buffer = new VulkanBuffer[Int]("test/ints", 2)
      device.uploads.write(buffer.all)(i => 3 - i).await()
      val list = device.queue.record("test/late")(_.read(buffer.all, readback))
      buffer.close()
      device.queue.flush()
      assert(device.lifetimes.waitingCount == 1 && device.lifetimes.oldest.nn == "test/late")

      device.queue.submit(list)
      assert(ints(readback.await()) == Seq(3, 2) && device.lifetimes.waitingCount == 0)
    }
  }

  cardTest("a forgotten list is named by the close of its device, with what it held") { card =>
    val device = new VulkanDevice(card.instance, on = card)
    device.queue.record("test/forgotten")(_ => ())
    new VulkanTestFence("test/held")(using device).close()
    device.queue.flush()
    assert(device.lifetimes.waitingCount == 1)
    val leak = intercept[VulkanLeakException](device.close())
    assert(leak.getMessage == s"$card: 1 left open, 0 B\n  test/forgotten: a command list neither submitted nor closed")
    card.instance.messages.throwKept()
  }

  deviceTest("a list closed instead of submitted holds nothing, and its readback may be read into again") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val readback = scope(new VulkanReadback("test/readback", 4))
      device.uploads.write(buffer.all)(_ => 9)
      val list = device.queue.record("test/given up")(_.read(buffer.all, readback))
      assert(readback.ready == null)
      list.close()
      list.close()
      assert(device.lifetimes.oldest.nn == "uploads" && readback.ready == null)

      device.queue.run("test/read")(_.read(buffer.all, readback))
      assert(ints(readback.await()) == Seq(9))
    }
  }

  deviceTest("a readback read into by two lists one after another has the bytes of the last") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 2))
      val readback = scope(new VulkanReadback("test/readback", 4))
      device.uploads.write(buffer.all)(i => 5 + i)
      for (i <- 0 until 2) device.queue.run(s"test/$i")(_.read(buffer.slice(i, 1), readback))
      assert(ints(readback.await()) == Seq(6))
    }
  }

  deviceTest("a part of a buffer is read into the first bytes of a longer readback, not into a shorter one") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 4))
      val readback = scope(new VulkanReadback("test/readback", 12))
      device.uploads.write(buffer.all)(i => 10 + i)
      device.queue.run("test/list")(_.readFirst(buffer, count = 2, readback))
      assert(readback.await().toArray(ValueLayout.JAVA_INT).toSeq.take(2) == Seq(10, 11))
      device.uploads.write(buffer.all)(i => 20 + i)
      device.queue.run("test/list") { list =>
        assert(intercept[IllegalArgumentException](list.readFirst(buffer, count = 4, readback)).getMessage.contains("16 bytes of test/ints are read into test/readback of 12"))
        list.readFirst(buffer, count = 1, readback)
      }
      assert(readback.await().toArray(ValueLayout.JAVA_INT).toSeq .take(2) == Seq(20, 11))
    }
  }

  deviceTest("a wrong use of a list or of a readback is refused by the labels") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 2))
      val readback = scope(new VulkanReadback("test/readback", 8))
      device.uploads.write(buffer.all)(i => i)
      assert(intercept[IllegalStateException](readback.await()).getMessage == "test/readback is awaited and no list has read into it")

      val list = device.queue.record("test/list") { list =>
        assert(intercept[IllegalArgumentException](list.read(buffer.slice(0, 1), readback)).getMessage.contains("4 bytes of test/ints are read into test/readback of 8"))
        list.read(buffer.all, readback)
        assert(intercept[IllegalStateException](list.read(buffer.all, readback)).getMessage ==
          "test/readback is read into by the list \"test/list\", which is not submitted yet")
        assert(intercept[IllegalStateException](device.queue.submit(list)).getMessage.startsWith("the list \"test/list\" is Recording"))
      }
      assert(intercept[IllegalStateException](readback.await()).getMessage.contains("the list \"test/list\" that reads into it is not submitted"))
      assert(intercept[IllegalStateException](list.read(buffer.all, readback)).getMessage.startsWith("the list \"test/list\" is Recorded"))
      assert(intercept[IllegalArgumentException](device.queue.submit(list, list)).getMessage.contains("\"test/list\" is twice"))

      device.queue.submit(list).await()
      intercept[IllegalStateException](device.queue.submit(list))

      val closed = new VulkanBuffer[Int]("test/closed", 2)
      closed.close()
      val refused = intercept[IllegalStateException](device.queue.run("test/list")(_.read(closed.all, readback)))
      assert(refused.getMessage == "the list \"test/list\" uses test/closed, which is closed")
      assert(ints(readback.await()) == Seq(0, 1))
    }
  }

  deviceTest("a list is of its thread, and the queue of its owner") {
    val list = device.queue.begin("test/mine")
    new VulkanTestThread("a stranger")({
      val ofList = intercept[IllegalStateException](list.enterScope("theirs")).getMessage
      assert(ofList.contains("test/mine") && ofList.contains("a stranger"))
      for (use <- Seq(() => device.queue.flush(), () => device.queue.run("theirs")(_ => ()), () => device.close())) {
        val ofQueue = intercept[IllegalStateException](use()).getMessage
        assert(ofQueue.startsWith(s"the queue of $device belongs to") && ofQueue.contains("a stranger"))
      }
    }).join()
    list.close()
  }

  deviceTest("lists that throw while they are counted into a submit are not in the next one") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      device.uploads.write(buffer.all)(_ => 3)
      val readback = scope(new VulkanReadback("test/readback", 4))
      val list = device.queue.record("test/list")(_.read(buffer.all, readback))
      intercept[IllegalStateException](device.queue.submit(LazyList(1, 2).map(i => if (i == 1) list else throw new IllegalStateException("broken"))*))
      device.queue.run("test/other")(_ => ()).await()
      assert(list.state == VulkanListState.Recorded)

      device.queue.submit(LazyList(1).map { _ =>
        device.queue.run("test/before")(_ => ())
        list
      }*).await()
      assert(ints(readback.await()) == Seq(3))
    }
  }

  deviceTest("of two threads that read into one readback at once one is refused") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      device.uploads.write(buffer.all)(_ => 1)
      val readback = scope(new VulkanReadback("test/readback", 4))
      for (_ <- 0 until 2000) {
        val lists = Seq.fill(2)(device.queue.begin("test/list"))
        val ordered = new AtomicInteger
        val start = new CyclicBarrier(2)
        lists.map(list => new VulkanTestThread(list.label)({
          start.await()
          try {
            readback.order(list)
            ordered.incrementAndGet()
          } catch { case _: IllegalStateException => () }
        })).foreach(_.join())
        assert(ordered.get == 1)
        readback.givenUp(lists.head)
        lists.foreach(_.close())
      }
    }
  }

  deviceTest("a scope is left when it is the innermost, and one left open inside a bracket ends with it") {
    val list = device.queue.begin("test/list")
    val record = list.record
    assert(intercept[IllegalStateException](list.leaveScope()).getMessage == "the list \"test/list\" leaves a scope that is not open")
    list.enterScope("outer")
    list.beginCompute("bracket")
    assert(intercept[IllegalStateException](list.leaveScope()).getMessage == "the list \"test/list\" leaves a scope that is not open")
    list.enterScope("left open")
    list.endCompute()
    list.enterScope("after")
    list.leaveScope()
    list.leaveScope()
    list.end()
    assert((0 until record.rowCount).map(record.parentOf) == Seq(-1, 0, 1, 0))
    assert((0 until record.rowCount).map(record.cpuNsOf(_) >= 0) == Seq(true, true, false, true))
    list.close()
  }

  deviceTest("a pass refused after the barriers of its first image leaves none of them to the next list of the same object") {
    withScope { scope =>
      val Seq(kept, dropped) = Seq("test/kept", "test/dropped").map { label =>
        scope(new VulkanImage(VulkanImageInfo(label, VulkanFormat.Rgba8, 4, 4, target = true)))
      }
      val texels = noise(kept.whole, seed = 1)
      upload(kept.whole, texels)
      val list = device.queue.begin("test/refused")
      list.render(new VulkanRenderPass("dropping", ArraySeq(VulkanAttachment(dropped.whole, VulkanLoad.Discard, store = false))))(_ => ())
      val both = new VulkanRenderPass("both", ArraySeq(kept, dropped).map(image => VulkanAttachment(image.whole, VulkanLoad.Keep)))
      assert(intercept[IllegalStateException](list.render(both)(_ => ())).getMessage.contains("test/dropped is copied or loaded by a pass, and nothing is there"))
      list.close()

      Iterator.continually(device.queue.begin("test/next")).tapEach(next => scope(next)).takeWhile(_ ne list).foreach(_ => ())
      val readback = scope(new VulkanReadback("test/readback", kept.whole.bytes))
      list.read(kept.whole, readback)
      list.end()
      device.queue.submit(list)
      assert(isSame(bytes(readback), texels))
    }
  }

  deviceTest("a submit refused to a stranger does not touch the submit of the owner") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val readback = scope(new VulkanReadback("test/readback", 4))
      device.uploads.write(buffer.all)(_ => 3)
      val mine = device.queue.record("test/mine")(_.read(buffer.all, readback))
      val theirs = device.queue.record("test/theirs")(_ => ())
      def refusedToStranger(): VulkanCommandList = {
        new VulkanTestThread("a stranger")({
          intercept[IllegalStateException](device.queue.submit(theirs))
          intercept[IllegalStateException](device.queue.submit(Seq(theirs)*))
        }).join()
        theirs
      }
      device.queue.submit(LazyList.from(0).take(2).map(i => if (i == 0) mine else refusedToStranger())*)
      assert(ints(readback.await()) == Seq(3) && theirs.state != VulkanListState.Recorded)
    }
  }

  deviceTest("the owner hands the queue over and gets it back") {
    val mine = Thread.currentThread()
    val isHandedOver = new CountDownLatch(1)
    val next = new VulkanTestThread("the next owner")({
      isHandedOver.await()
      device.queue.run("test/theirs")(_ => ()).await()
      device.queue.handOver(mine)
    })
    device.queue.handOver(next.thread)
    intercept[IllegalStateException](device.queue.flush())
    isHandedOver.countDown()
    next.join()
    device.queue.flush()
  }

  deviceTest("a wait past its time says what has not happened and who must act") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      gate.holding {
        val ticket = device.queue.run("test/held")(_ => ())
        assert(intercept[VulkanException](ticket.await(timeoutNs = 1_000_000)).getMessage == s"$device has not done the submit ${ticket.value} in 0.001 s")
      }

      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      new VulkanTestThread("a loader")({
        val written = device.uploads.write(buffer.all)(_ => 1)
        val late = intercept[VulkanException](written.await(timeoutNs = 1_000_000)).getMessage
        assert(late.startsWith("what is waited for was not submitted in 0.001 s") && late.endsWith("must call submit or flush"))
        assert(late.contains(device.queue.owner.toString))
      }).join()
    }
  }

  deviceTest("a ticket, a readback and frames are waited for as long as the device has patience, a processor more than a card") {
    withScope { scope =>
      val seconds = if (device.physical.driver.startsWith("llvmpipe")) "60.0" else "10.0"
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 1))
      val readback = scope(new VulkanReadback("test/readback", 4))
      val frames = scope(new VulkanFrames(inFlight = 1))
      val gate = scope(new VulkanTestGate)
      gate.holding {
        val ticket = frames.frame(list => list.read(buffer.all, readback))
        for (wait <- ArraySeq(() => ticket.await(), () => readback.await(), () => frames.await())) {
          val late = intercept[VulkanException](VulkanTestFaults.failing(device, "vkWaitSemaphores", VK_TIMEOUT)(wait())).getMessage
          assert(late == s"$device has not done the submit ${ticket.value} in $seconds s")
        }
      }
    }
  }

  deviceTest("a message of validation is thrown by the submit after the call") {
    val thrown = intercept[VulkanValidationException] {
      device.queue.run("test/invalid")(_ => VulkanInvalidUse.bufferOfNoBytes(device))
    }
    assert(thrown.getMessage.startsWith("VUID-VkBufferCreateInfo-size-00912"))
    device.queue.flush()
  }

  cardTest("on a lost device tickets are done, a wait throws by name and the close frees") { card =>
    val device = new VulkanDevice(card.instance, on = card)
    val buffer = new VulkanBuffer[Int]("test/ints", 1)(using summon, device)
    val written = device.uploads.write(buffer.all)(_ => 1)
    device.queue.timeline.lose()
    assert(written.isDone(using device))
    assert(intercept[VulkanException](written.await()(using device)).getMessage.contains("VK_ERROR_DEVICE_LOST"))
    buffer.close()
    device.close()
    card.instance.messages.throwKept()
  }

  deviceTest("the record has a row for each scope and copy, with their bytes") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/ints", 8))
      val readbacks = Seq.tabulate(20)(i => scope(new VulkanReadback(s"test/readback $i", 4 * (1 + i % 8))))
      device.uploads.write(buffer.all)(i => i)
      val list = device.queue.record("test/record") { list =>
        list.scope("outer") {
          list.scope("inner") {
            readbacks.foreach(readback => list.read(buffer.slice(0, (readback.bytes / 4).toInt), readback))
          }
        }
        list.scope("after")(())
      }
      val record = list.record
      assert(record.rowCount == 23)
      assert(Seq(0, 1, 2, 22).map(record.labelOf) == Seq("outer", "inner", "test/readback 0", "after"))
      assert(Seq(0, 1, 2, 21, 22).map(record.parentOf) == Seq(-1, 0, 1, 1, -1))
      assert(Seq(1, 2).map(record.kindOf) == Seq(VulkanRowKind.Scope, VulkanRowKind.Read))
      assert((2 until 22).map(record.bytesOf) == readbacks.map(_.bytes) && record.bytesOf(1) == 0)
      assert(record.cpuNsOf(0) >= record.cpuNsOf(1) && record.cpuNsOf(1) > 0)
      list.close()
    }
  }
}
