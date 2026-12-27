package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestPictures.*
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.{VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, vkCmdClearColorImage}
import org.lwjgl.vulkan.VK13.{VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, vkCmdPipelineBarrier2}
import org.lwjgl.vulkan.{VkClearColorValue, VkDependencyInfo, VkImageMemoryBarrier2, VkImageSubresourceRange}

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Using

class VulkanCopiesSuite extends VulkanDeviceSuite {
  private val square = VulkanImageInfo("test/image", VulkanFormat.Rgba8, 8, 8)

  deviceTest("lists of two threads use one image, and what comes out follows the order of the submit, not of the recording") {
    withScope { scope =>
      val threads = 2
      val image = scope(new VulkanImage(square))
      val sources = Seq.tabulate(threads)(i => filled(scope, s"test/source $i", seed = 10 + i))
      val seen = Seq.tabulate(threads)(i => scope(new VulkanReadback(s"test/seen by $i", image.whole.bytes)))
      upload(image.whole, noise(image.whole, seed = 1))
      val texels = read(image.whole) +: sources.map(source => read(source.whole))

      for (order <- Seq(Seq(0, 1), Seq(1, 0)); isTogether <- Seq(true, false)) {
        upload(image.whole, texels(0))
        val lists = new Array[VulkanCommandList](threads)
        // each begins before the other ends
        val begun = new java.util.concurrent.CyclicBarrier(threads)
        val recorders = for (i <- 0 until threads) yield new VulkanTestThread(s"recorder $i")({
          lists(i) = device.queue.record(s"test/list $i") { list =>
            begun.await()
            list.read(image.whole, seen(i))
            list.copy(sources(i).whole, image.whole)
            begun.await()
          }
        })
        recorders.foreach(_.join())
        if (isTogether) device.queue.submit(order.map(lists(_))*) else order.foreach(i => device.queue.submit(lists(i)))

        assert(isSame(bytes(seen(order(0))), texels(0)))
        assert(isSame(bytes(seen(order(1))), texels(1 + order(0))))
        assert(isSame(read(image.whole), texels(1 + order(1))))
      }
    }
  }

  deviceTest("an image is read, written and read again in one list") {
    withScope { scope =>
      val image = filled(scope, "test/image", seed = 1)
      val other = filled(scope, "test/other", seed = 2)
      val readbacks = Seq.tabulate(3)(i => scope(new VulkanReadback(s"test/readback $i", image.whole.bytes)))
      val (first, second) = (read(image.whole), read(other.whole))
      device.queue.run("test/list") { list =>
        list.read(image.whole, readbacks(0))
        list.copy(other.whole, image.whole)
        list.read(image.whole, readbacks(1))
        list.read(other.whole, readbacks(2))
      }
      assert(isSame(bytes(readbacks(0)), first) && isSame(bytes(readbacks(1)), second) && isSame(bytes(readbacks(2)), second))
    }
  }

  deviceTest("some mips and layers are copied into others, of an image itself too") {
    withScope { scope =>
      val image = scope(new VulkanImage(square.copy(format = VulkanFormat.Bc7, width = 26, height = 14, mipLevels = 4, layers = 3)))
      val small = scope(new VulkanImage(square.copy(label = "test/small", format = VulkanFormat.Bc7Srgb, width = 13, height = 7, mipLevels = 3)))
      upload(image.whole, noise(image.whole, seed = 1))
      upload(small.whole, noise(small.whole, seed = 2))
      val untouched = read(image.view(layers = 0 to 0))
      device.queue.run("test/copies") { list =>
        list.copy(small.whole, image.view(mips = 1 to 3, layers = 1 to 1))
        list.copy(image.view(layers = 1 to 1), image.view(layers = 2 to 2))
      }
      for (layer <- 1 to 2) assert(isSame(read(image.view(mips = 1 to 3, layers = layer to layer)), read(small.whole)))
      assert(isSame(read(image.view(layers = 0 to 0)), untouched))
    }
  }

  deviceTest("images of several samples are copied whole, those of depth too") {
    withScope { scope =>
      for (format <- Seq(VulkanFormat.Rgba16Float, VulkanFormat.D32Float)) {
        val target = square.copy(format = format, samples = 4, target = true)
        val (from, to) = (scope(new VulkanImage(target)), scope(new VulkanImage(target.copy(label = "test/to"))))
        device.queue.run("test/samples") { list =>
          list.use(from.whole, VulkanImageUse.CopyDestination)
          list.copy(from.whole, to.whole)
        }
      }
    }
  }

  deviceTest("a blit scales, and turns one format into another") {
    withScope { scope =>
      val large = scope(new VulkanImage(square.copy(width = 4, height = 2)))
      device.uploads.writeImage(large) { segment =>
        for (i <- 0 until 8) segment.setAtIndex(ValueLayout.JAVA_INT, i, if (i % 4 < 2) 0xff0000ff else 0xff00ff00)
      }
      val small = scope(new VulkanImage(square.copy(label = "test/small", format = VulkanFormat.Bgra8, width = 2, height = 1)))
      val floats = scope(new VulkanImage(square.copy(label = "test/floats", format = VulkanFormat.Rgba32Float, width = 1, height = 1)))
      device.queue.run("test/blits") { list =>
        list.blit(large.whole, small.whole)
        list.blit(small.whole, floats.whole)
      }
      assert(read(small.whole).map(_ & 0xff).toSeq == Seq(0, 0, 255, 255, 0, 255, 0, 255))
      val mean = java.nio.ByteBuffer.wrap(read(floats.whole)).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
      assert(Seq.tabulate(4)(mean.get(_)).zip(Seq(0.5f, 0.5f, 0f, 1f)).forall((value, expected) => Math.abs(value - expected) < 0.01f))
    }
  }

  deviceTest("an image nobody has written into is not copied from, whatever the order of recording") {
    withScope { scope =>
      val image = scope(new VulkanImage(square.copy(mipLevels = 2)))
      val source = filled(scope, "test/source", seed = 1)
      val mip = image.view(mips = 0 to 0)
      val readback = scope(new VulkanReadback("test/readback", mip.bytes))
      def reads(): VulkanCommandList = device.queue.record("test/reads")(_.read(mip, readback))
      def writes(): VulkanCommandList = device.queue.record("test/writes")(_.copy(source.whole, mip))
      def refused(lists: VulkanCommandList*): Unit = {
        val last = device.queue.timeline.last
        assert(intercept[IllegalStateException](device.queue.submit(lists*)).getMessage ==
          "the list \"test/reads\": mip 0 of layer 0 of test/image is copied or loaded by a pass, and nothing is there: it was never written, " +
            "or a pass with `store = false` was the last")
        assert(device.queue.timeline.last == last)
      }

      val reader = reads()
      refused(reader)
      val writer = writes()
      refused(reader, writer)
      device.queue.submit(writer, reader)
      assert(isSame(bytes(readback), read(source.whole)))
      device.queue.submit(reads())
      assert(intercept[IllegalStateException](read(image.whole)).getMessage.contains("mip 1 of layer 0 of test/image is copied"))
      device.queue.flush().await()
      assert(device.lifetimes.oldest == null)
    }
  }

  deviceTest("a list tells whether an image holds something: written before, written or dropped by the list itself") {
    withScope { scope =>
      val image = scope(new VulkanImage(square.copy(mipLevels = 2, target = true)))
      val first = image.view(mips = 0 to 0)
      def cleared(view: VulkanImageView, store: Boolean): VulkanRenderPass =
        new VulkanRenderPass("test/cleared", ArraySeq(VulkanAttachment(view, VulkanLoad.Clear(0f, 0f, 0f, 1f), store)))

      device.queue.run("test/stores") { list =>
        assert(!list.holds(image))
        list.render(cleared(first, store = true))(_ => ())
        assert(list.holds(image) && !list.holds(image, mip = 1))
      }
      device.queue.run("test/drops") { list =>
        assert(list.holds(image) && !list.holds(image, mip = 1))
        list.render(cleared(first, store = false))(_ => ())
        assert(!list.holds(image))
      }
      device.queue.run("test/after")(list => assert(!list.holds(image)))
    }
  }

  deviceTest("a copy that does not fit is refused by the names of both images") {
    withScope { scope =>
      val image = filled(scope, "test/image", seed = 1)
      def another(label: String, change: VulkanImageInfo => VulkanImageInfo): VulkanImageView =
        scope(new VulkanImage(change(square).copy(label = label))).whole
      val larger = another("test/larger", _.copy(width = 16))
      val depth = another("test/depth", _.copy(format = VulkanFormat.D32Float))
      val samples = another("test/samples", _.copy(samples = 4, target = true))
      val packed = another("test/packed", _.copy(format = VulkanFormat.Bc7))
      val mips = another("test/mips", _.copy(mipLevels = 2))
      val readback = scope(new VulkanReadback("test/readback", 256))
      val closed = new VulkanImage(square.copy(label = "test/closed"))
      closed.close()

      val list = device.queue.begin("test/list")
      def refused(use: => Unit): String = intercept[IllegalArgumentException](use).getMessage
      for (other <- Seq(larger, depth, samples, packed, mips)) {
        assert(refused(list.copy(image.whole, other)).contains(s"test/image of 8x8 Rgba8 is copied into $other of ${other.image.shape}"))
      }
      assert(refused(list.copy(image.whole, image.whole)).contains("test/image is copied into test/image, a part of itself"))
      assert(refused(list.blit(image.whole, mips)).contains("test/image into test/mips"))
      assert(refused(list.blit(samples, image.whole)).contains("test/samples has 4 samples"))
      assert(refused(list.blit(image.whole, depth)).contains("a blit of test/image into test/depth"))
      assert(refused(list.read(samples, readback)).contains("test/samples has 4 samples"))
      assert(refused(list.read(larger, readback)).contains("512 bytes of test/larger are read into test/readback of 256"))
      assert(intercept[VulkanException](list.blit(image.whole, packed)).getMessage == s"test/packed: $device has no blits into images of Bc7")
      for (use <- Seq[() => Unit](
        () => list.copy(closed.whole, image.whole),
        () => list.blit(image.whole, closed.whole),
        () => list.read(closed.whole, readback),
        () => list.use(closed.whole, VulkanImageUse.Sampled))) {
        assert(intercept[IllegalStateException](use()).getMessage == "the list \"test/list\" uses test/closed, which is closed")
      }
      list.end()
      assert(intercept[IllegalStateException](list.copy(larger, larger)).getMessage.startsWith("the list \"test/list\" is Recorded"))
      list.close()
    }
  }

  deviceTest("the record has a row for a copy, a blit and a read, with their bytes") {
    withScope { scope =>
      val image = filled(scope, "test/image", seed = 1)
      val half = scope(new VulkanImage(square.copy(label = "test/half", width = 4)))
      val readback = scope(new VulkanReadback("test/readback", image.whole.bytes))
      val other = scope(new VulkanImage(square.copy(label = "test/other")))
      val list = device.queue.record("test/record") { list =>
        list.copy(image.whole, other.whole)
        list.blit(image.whole, half.whole)
        list.read(image.whole, readback)
      }
      val record = list.record
      val rows = Seq.tabulate(record.rowCount)(i => (record.kindOf(i), record.labelOf(i), record.bytesOf(i), record.copiesOf(i)))
      assert(rows == Seq(
        (VulkanRowKind.Copy, "test/other", 256L, 1L),
        (VulkanRowKind.Copy, "test/half", 128L, 1L),
        (VulkanRowKind.Read, "test/readback", 256L, 1L)))
      list.close()
    }
  }

  deviceTest("commands of one's own between uses are silent, and without the second use the layer names the hazard") {
    withScope { scope =>
      val image = filled(scope, "test/image", seed = 1)
      def clears(usesTwice: Boolean): Unit = device.queue.run("test/clears") { list =>
        list.use(image.whole, VulkanImageUse.CopyDestination)
        clear(list, image, red = 0f)
        if (usesTwice) list.use(image.whole, VulkanImageUse.CopyDestination)
        clear(list, image, red = 1f)
      }
      clears(usesTwice = true)
      assert(read(image.whole).map(_ & 0xff).take(4).toSeq == Seq(255, 0, 0, 0))
      assert(intercept[VulkanValidationException](clears(usesTwice = false)).getMessage.startsWith("SYNC-HAZARD-WRITE-AFTER-WRITE"))
    }
  }

  deviceTest("shaders sample an image between uploads and copies, in lists of their own and in one, and the layer is silent") {
    withScope { scope =>
      val image = filled(scope, "test/image", seed = 1)
      val source = filled(scope, "test/source", seed = 2)
      val probe = scope(VulkanProbe.samples(image.whole))
      for (round <- 0 until 2) {
        device.queue.run("test/samples")(probe.run)
        upload(image.whole, noise(image.whole, seed = round))
        device.queue.run("test/samples")(probe.run)
        device.queue.run("test/copies")(_.copy(source.whole, image.whole))
        device.queue.run("test/both") { list =>
          probe.run(list)
          list.copy(source.whole, image.whole)
          list.use(image.whole, VulkanImageUse.Sampled)
          probe.run(list)
        }
      }
    }
  }

  deviceTest("an image is at rest in the layout for sampling: new, after an upload, after a copy") {
    withScope { scope =>
      val fresh = scope(new VulkanImage(square.copy(mipLevels = 3, layers = 2)))
      val source = filled(scope, "test/source", seed = 1)
      val copied = scope(new VulkanImage(square.copy(label = "test/copied", mipLevels = 2)))
      device.queue.run("test/copy")(_.copy(source.whole, copied.view(mips = 0 to 0)))
      for (image <- Seq(fresh, source, copied)) {
        device.queue.run("test/leaves")(leave(VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL, image.whole, _))
        val wrong = intercept[VulkanValidationException](device.queue.run("test/leaves")(leave(VK_IMAGE_LAYOUT_GENERAL, image.whole, _)))
        assert(wrong.getMessage.contains(image.label) && wrong.getMessage.contains("VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL"), wrong.getMessage)
      }
    }
  }

  private def filled(scope: CloseableScope, label: String, seed: Int)(using VulkanDevice): VulkanImage = {
    val image = scope(new VulkanImage(square.copy(label = label)))
    upload(image.whole, noise(image.whole, seed))
    image
  }

  /** out of `layout`, which the validation layer compares with the real one, and into the one of the rest */
  private def leave(layout: Int, view: VulkanImageView, list: VulkanCommandList): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val barriers = VkImageMemoryBarrier2.calloc(1, stack).sType$Default()
      .srcStageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
      .dstStageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
      .image(view.image.handle)
    barriers.subresourceRange().set(view.image.aspect, view.firstMip, view.mipCount, view.firstLayer, view.layerCount)
    for ((from, to) <- Seq((layout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL), (VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL))) {
      barriers.oldLayout(from).newLayout(to)
      vkCmdPipelineBarrier2(list.vk, VkDependencyInfo.calloc(stack).sType$Default().pImageMemoryBarriers(barriers))
    }
  }

  private def clear(list: VulkanCommandList, image: VulkanImage, red: Float): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val color = VkClearColorValue.calloc(stack).float32(0, red)
    val range = VkImageSubresourceRange.calloc(stack).set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1)
    vkCmdClearColorImage(list.vk, image.handle, VulkanImageUse.CopyDestination.layout, color, range)
  }
}
