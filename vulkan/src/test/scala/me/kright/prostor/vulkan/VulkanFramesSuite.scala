package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestRecords.labelsOf

import java.util.concurrent.LinkedBlockingQueue
import scala.collection.mutable.ArrayBuffer

class VulkanFramesSuite extends VulkanDeviceSuite {
  private val momentNs = 1_000_000L

  private def framesOf(history: VulkanFrameHistory): Seq[VulkanFrame] = (0 until history.length).map(history(_))

  for (inFlight <- 1 to 3) {
    deviceTest(s"with $inFlight in flight await waits for the frame of $inFlight frames ago and for no later one, frame never waits") {
      withScope { scope =>
        val frames = scope(new VulkanFrames(inFlight))
        val gate = scope(new VulkanTestGate)
        frames.frame(_ => ()).await()
        val held = gate.holding {
          val held = Seq.fill(inFlight) {
            frames.await(timeoutNs = momentNs)
            frames.frame(_ => ())
          }
          assert(intercept[VulkanException](frames.await(timeoutNs = momentNs)).getMessage.contains(s"has not done the submit ${held.head.value}"))
          val ahead = Seq.fill(5)(frames.frame(_ => ()))
          assert((held ++ ahead).forall(ticket => !ticket.isDone && !ticket.isAwaited) && frames.history.completed.nn.number == 1)
          held ++ ahead
        }
        frames.await()
        assert(held(held.length - inFlight).isDone && frames.history.completed.nn.number >= 1 + held.length - inFlight + 1)
        assert(held.map(_.isAwaited) == held.indices.map(_ <= held.length - inFlight))
        while (!held.last.isDone) Thread.onSpinWait()
        assert(held.last.isAwaited == (inFlight == 1))
        held.last.await()
        assert(held.last.isAwaited && frames.history.completed.nn.number == 1 + held.length)
      }
    }
  }

  deviceTest("a wait that ran out of time and the one after it are both in the time of the frame") {
    withScope { scope =>
      val frames = scope(new VulkanFrames(inFlight = 1))
      val gate = scope(new VulkanTestGate)
      gate.holding {
        frames.frame(_ => ())
        intercept[VulkanException](frames.await(timeoutNs = 20 * momentNs))
      }
      frames.await()
      frames.frame(_ => Thread.sleep(3))
      frames.await()
      frames.frame(_ => ()).await()
      val Seq(first, second, third) = framesOf(frames.history): @unchecked
      assert(first.awaitNs == 0 && first.periodNs == VulkanRecord.unknown)
      // Windows ends a wait up to a moment early
      assert(second.awaitNs >= 19 * momentNs && second.cpuNs >= 3 * momentNs && second.periodNs >= second.awaitNs)
      assert(third.awaitNs < 20 * momentNs && third.periodNs >= second.cpuNs)
    }
  }

  deviceTest("a body that throws ends no frame: what was submitted before it is of the next one") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      for (i <- 1 to 5) {
        frames.await()
        device.queue.run("test/before")(_.scope(s"before $i")(()))
        val thrown = intercept[IllegalStateException] {
          frames.frame(_.scope("lost") {
            throw new IllegalStateException("on purpose")
          })
        }
        assert(thrown.getMessage == "on purpose")
        frames.await()
        frames.frame(_.scope(s"frame $i")(()))
      }
      device.queue.run("test/after")(_ => ()).await()
      assert(framesOf(frames.history).map(frame => labelsOf(frame.record)) == (1 to 5).map(i => Seq(s"before $i", s"frame $i")))
    }
  }

  deviceTest("a frame whose submit is refused is not ended") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      val empty = scope(new VulkanImage(VulkanImageInfo("test/empty", VulkanFormat.Rgba8, 4, 4)))
      val readback = scope(new VulkanReadback("test/readback", empty.whole.bytes))
      device.queue.run("test/before")(_.scope("before")(()))
      intercept[IllegalStateException](frames.frame(_.read(empty.whole, readback)))
      frames.frame(_.scope("next")(())).await()
      assert(framesOf(frames.history).map(frame => (frame.number, labelsOf(frame.record))) == Seq((1, Seq("uploads", "before", "next"))))
    }
  }

  deviceTest("a frame that was sent is ended though its submit throws a message of validation") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      intercept[VulkanValidationException] {
        frames.frame(_.scope("invalid")(VulkanInvalidUse.bufferOfNoBytes(device)))
      }
      frames.frame(_.scope("next")(())).await()
      assert(framesOf(frames.history).map(frame => labelsOf(frame.record)) == Seq(Seq("invalid"), Seq("next")))
    }
  }

  deviceTest("the last frames have the rows, times and bytes of all lists and uploads, with loaders on other threads") {
    withScope { scope =>
      val (loaders, listsOfLoader, floats) = (3, 80, 1024)
      val frames = scope(new VulkanFrames(kept = 16))
      val buffer = scope(new VulkanBuffer[Int]("test/ints", floats * loaders))
      val recorded = new LinkedBlockingQueue[VulkanCommandList]()
      val threads = for (loader <- 0 until loaders) yield new VulkanTestThread(s"loader $loader")({
        for (i <- 0 until listsOfLoader) {
          val written = device.uploads.write(buffer.slice(loader * floats, floats))(k => k)
          recorded.put(device.queue.record(s"test/$loader")(_.scope(s"list $loader $i")(Thread.`yield`())))
          if (i % 8 == 7) written.await()
        }
      })

      val expected = ArrayBuffer[Seq[String]]()
      var uploadedBytes = 0L
      var checked = 0L
      while (threads.exists(_.thread.isAlive) || !recorded.isEmpty) {
        frames.await()
        val labels = ArrayBuffer[String]()
        for (_ <- 0 until 1 + expected.length % 3) {
          val list = recorded.poll()
          if (list != null) {
            labels += list.record.labelOf(0)
            device.queue.submit(list)
          } else device.queue.flush()
        }
        labels += s"frame ${expected.length + 1}"
        frames.frame(_.scope(labels.last)(()))
        expected += labels.toSeq

        for (frame <- framesOf(frames.history) if frame.number > checked) {
          uploadedBytes += check(frame, expected(frame.number.toInt - 1))
          checked = frame.number
        }
      }
      threads.foreach(_.join())
      frames.frame(_ => ()).await()
      for (frame <- framesOf(frames.history) if frame.number > checked && frame.number <= expected.length) {
        uploadedBytes += check(frame, expected(frame.number.toInt - 1))
        checked = frame.number
      }
      uploadedBytes += check(frames.history.completed.nn, Seq.empty)

      info(s"${expected.length} frames")
      assert(checked == expected.length && frames.history.length == Math.min(16, expected.length + 1))
      assert(uploadedBytes == loaders * listsOfLoader * floats * 4L)
      assert(expected.map(_.length - 1).sum == loaders * listsOfLoader)
    }
  }

  /** @return bytes uploaded in the frame */
  private def check(frame: VulkanFrame, lists: Seq[String])(using VulkanDevice): Long = {
    val record = frame.record
    val (uploads, scopes) = (0 until record.rowCount).partition(record.kindOf(_) == VulkanRowKind.Uploads)
    assert(scopes.map(record.labelOf) == lists, s"frame ${frame.number}")
    assert(scopes.forall(record.cpuNsOf(_) > 0) && uploads.forall(record.cpuNsOf(_) == VulkanRecord.unknown))
    assert(frame.listCount == uploads.length + Math.max(scopes.length, 1))
    if (device.has(VulkanFeature.Timestamps)) {
      assert((0 until record.rowCount).forall(record.gpuNsOf(_) >= 0))
      assert(frame.gpuNs == (0 until record.rowCount).map(record.gpuNsOf).sum)
    }
    uploads.map(record.bytesOf).sum
  }

  cardTest("without timestamps the history goes on, only the times of the GPU are unknown") { card =>
    given device: VulkanDevice = new VulkanDevice(card.instance, VulkanNeeds(without = Set(VulkanFeature.Timestamps)), card)
    val frames = new VulkanFrames
    for (i <- 1 to 5) {
      frames.await()
      frames.frame(_.scope(s"frame $i")(()))
    }
    frames.frame(_ => ()).await()
    assert(framesOf(frames.history).map(frame => labelsOf(frame.record)) == (1 to 5).map(i => Seq(s"frame $i")) :+ Seq.empty)
    assert(frames.history(0).gpuNs == VulkanRecord.unknown && frames.history(0).cpuNs > 0)
    frames.close()
    device.close()
    card.instance.messages.throwKept()
  }

  deviceTest("a device has one VulkanFrames at a time, and one that is closed is refused") {
    val frames = new VulkanFrames
    assert(intercept[IllegalStateException](new VulkanFrames).getMessage == s"$device has frames already, they are not closed")
    frames.frame(_.scope("first")(())).await()
    frames.close()
    device.queue.run("test/after")(_ => ()).await()
    assert(frames.history.length == 1)
    assert(intercept[IllegalStateException](frames.frame(_ => ())).getMessage == s"the frames of $device are closed")
    intercept[IllegalStateException](frames.await())
    new VulkanFrames().close()
  }

  deviceTest("frames are of the owner of the queue") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      new VulkanTestThread("a stranger")({
        for (use <- Seq(() => frames.await(), () => frames.frame(_ => ()), () => frames.close(), () => new VulkanFrames)) {
          assert(intercept[IllegalStateException](use()).getMessage.contains("is called from"))
        }
      }).join()
    }
  }

  deviceTest("the report of a frame as text") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      val large = scope(new VulkanBuffer[Int]("test/large", 1 << 20))
      val readback = scope(new VulkanReadback("test/meter", 1 << 20))
      for (_ <- 0 until 20) {
        frames.await()
        for (part <- 0 until 3) device.uploads.write(large.slice(part << 18, 1 << 18))(i => i)
        frames.frame { list =>
          list.scope("shadows")(())
          list.scope("picture") {
            list.scope("bloom") {
              list.read(large.slice(0, 1 << 18), readback)
            }
          }
        }
      }
      readback.await()
      val text = VulkanReport.of(frames.history.completed.nn).text
      info(text)
      assert(text.startsWith("frame 20, ms: "))
      assert(text.linesIterator.drop(2).map(_.drop(36).trim).toSeq == Seq("uploads  (barriers 1)", "shadows", "picture", "bloom", "test/meter"))
    }
  }
}
