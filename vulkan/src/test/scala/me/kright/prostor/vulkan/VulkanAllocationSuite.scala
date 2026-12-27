package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.ThreadAllocations

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq

class VulkanAllocationSuite extends VulkanAllocationTests {
  private var seenNs = 0L

  deviceTest("a list with scopes and a copy, an upload, a submit, a wait and the times of the rows allocate nothing") {
    VulkanTestData.withScope { scope =>
      val constants = scope(new VulkanBuffer[TestRecord]("test/constants", 4))
      val readback = scope(new VulkanReadback("test/readback", constants.all.bytes))
      val times = new VulkanNodes
      requireQuiet(frame(constants, readback, times, _))
    }
  }

  deviceTest("an upload into an image, a copy of it, a blit and a read allocate nothing") {
    VulkanTestData.withScope { scope =>
      val info = VulkanImageInfo("test/image", VulkanFormat.Rgba8, 8, 8, mipLevels = 3, layers = 2)
      val image = scope(new VulkanImage(info))
      val copied = scope(new VulkanImage(info.copy(label = "test/copied")))
      val texels = MemorySegment.ofArray(new Array[Byte](256))
      for (mip <- 0 until 3; layer <- 0 until 2) device.uploads.writeImage(image, mip, layer)(_ => ())
      val views = ImageFrameViews(image.whole, copied.whole, copied.view(mips = 0 to 0), copied.view(mips = 1 to 1))
      val readback = scope(new VulkanReadback("test/readback", copied.whole.bytes))
      requireQuiet(imageFrame(views, texels, readback, _))
    }
  }

  deviceTest("copies of rectangles into another image and within one allocate nothing") {
    VulkanTestData.withScope { scope =>
      val images = ArraySeq("test/image", "test/other").map(label => scope(new VulkanImage(VulkanImageInfo(label, VulkanFormat.D16, 64, 64))))
      images.foreach(device.uploads.writeImage(_)(_ => ()))
      val rectangles = new VulkanCopyRectangles
      requireQuiet(rectanglesFrame(images(0).whole, images(1).whole, rectangles, _))
    }
  }

  deviceTest("frames with a history, read every frame, allocate nothing") {
    VulkanTestData.withScope { scope =>
      val frames = scope(new VulkanFrames(kept = 8))
      val constants = scope(new VulkanBuffer[TestRecord]("test/constants", 4))
      val readbacks = ArraySeq.tabulate(3)(i => scope(new VulkanReadback(s"test/readback $i", constants.all.bytes)))
      requireQuiet(historyFrame(frames, constants, readbacks, _))
      assert(frames.history.length == 8 && frames.history.completed.nn.listCount == 3 && seenNs > 0)
    }
  }

  deviceTest("a frame that waits for the GPU for the first times, by code not compiled yet, allocates nothing in the wait") {
    VulkanTestData.withScope { scope =>
      val frames = scope(new VulkanFrames(inFlight = 1))
      val bytes = Seq.fill(40) {
        frames.frame(_ => ())
        ThreadAllocations.during(frames.await())
      }
      info(s"bytes a wait: ${bytes.mkString(", ")}")
      assert(bytes.drop(20).forall(_ == 0))
    }
  }

  private def imageFrame(views: ImageFrameViews, texels: MemorySegment, readback: VulkanReadback, i: Int)(using VulkanDevice): Unit = {
    device.uploads.fill(views.image.image, mip = 0, layer = i % 2) { write =>
      MemorySegment.copy(texels, 0L, write.segment, write.offset, write.bytes)
    }
    val ticket = device.queue.run("test/frame") { list =>
      list.copy(views.image, views.copied)
      list.blit(views.copiedFirst, views.copiedSecond)
      list.read(views.copied, readback)
    }
    ticket.await()
  }

  private def rectanglesFrame(image: VulkanImageView, other: VulkanImageView, rectangles: VulkanCopyRectangles, i: Int)(using VulkanDevice): Unit = {
    rectangles.clear()
    var k = 0
    while (k < 20) {
      rectangles.add(fromX = k, fromY = i % 16, toX = 40, toY = 3 * k, width = 7, height = 3)
      k += 1
    }
    val ticket = device.queue.run("test/frame") { list =>
      list.copy(image, other, rectangles)
      list.copy(image, image, rectangles)
    }
    ticket.await()
  }

  private def historyFrame(frames: VulkanFrames, constants: VulkanBuffer[TestRecord], readbacks: ArraySeq[VulkanReadback], i: Int)(using VulkanDevice): Unit = {
    frames.await()
    val completed = frames.history.completed
    if (completed != null) seenNs += completed.gpuNs + frames.history.timings.root.children(0).cpuNs
    device.uploads.write(constants.all)(k => TestRecord(k.toFloat, i.toFloat, k))
    device.queue.run("test/before")(_.scope("before")(()))
    frames.frame { list =>
      list.scope("outer") {
        list.read(constants.all, readbacks(i % readbacks.length))
      }
    }
  }

  private def frame(constants: VulkanBuffer[TestRecord], readback: VulkanReadback, times: VulkanNodes, i: Int)(using VulkanDevice): Unit = {
    device.uploads.write(constants.all)(k => TestRecord(k.toFloat, i.toFloat, k))
    val list = device.queue.record("test/frame") { list =>
      list.scope("outer") {
        list.scope("inner") {
          list.read(constants.all, readback)
        }
      }
    }
    device.queue.submit(list).await()
    times.reset()
    times.add(list.record)
  }
}

private final case class ImageFrameViews(image: VulkanImageView, copied: VulkanImageView, copiedFirst: VulkanImageView, copiedSecond: VulkanImageView)
