package me.kright.prostor.inspector

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class ImageReaderSuite extends VulkanDeviceSuite {
  /** a texel of a mip of a layer holds x, y and 10 · mip + layer */
  private def marked(format: VulkanFormat)(using VulkanDevice): VulkanImage = {
    val image = new VulkanImage(VulkanImageInfo("test/marked", format, 16, 8, mipLevels = 2, layers = 2))
    for (mip <- 0 until 2; layer <- 0 until 2) {
      device.uploads.writeImage(image, mip, layer) { bytes =>
        val wide = 16 >> mip
        for (texel <- 0 until wide * (8 >> mip)) {
          for ((value, channel) <- Seq(texel % wide, texel / wide, 10 * mip + layer, 255).zipWithIndex) bytes.set(java.lang.foreign.ValueLayout.JAVA_BYTE, texel * 4L + channel, value.toByte)
        }
      }
    }
    image
  }

  deviceTest("a part of a mip of a layer comes as it is stored, each texel or every third") {
    withScope { scope =>
      val image = scope(marked(VulkanFormat.Rgba8))
      val reader = scope(new ImageReader(scope(new ShadercCompiler)))
      def bytes(numbers: ImageNumbers, x: Int, y: Int): Seq[Int] = (0 until 4).map(channel => Math.round(255 * numbers(x, y, channel)))

      for (mip <- 0 until 2; layer <- 0 until 2) {
        val numbers = scope(reader.read(image, mip, layer, 2, 1, 5, 3)).await()
        assert((numbers.width, numbers.height, numbers.channels) == (5, 3, 4))
        for (y <- 0 until 3; x <- 0 until 5) assert(bytes(numbers, x, y) == Seq(2 + x, 1 + y, 10 * mip + layer, 255))
      }
      val sparse = scope(reader.read(image, 0, 0, 1, 0, 15, 8, step = 3)).await()
      assert((sparse.width, sparse.height) == (5, 3))
      for (y <- 0 until 3; x <- 0 until 5) assert(bytes(sparse, x, y).take(2) == Seq(1 + 3 * x, 3 * y))
      assertThrows[IllegalArgumentException](reader.read(image, 0, 0, 10, 0, 7, 1))
      assertThrows[IllegalArgumentException](reader.read(image, 2, 0, 0, 0, 1, 1))
    }
  }

  deviceTest("an infinity and no number are found, stay out of the spread and are magenta") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/broken", VulkanFormat.Rgba32Float, 8, 4, target = true)))
      def cleared(red: Float): VulkanRenderPass = new VulkanRenderPass("test/cleared", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(red, 0.5f, 0f, 1f))))
      device.queue.run("test/clear") { list =>
        list.render(cleared(3f))(_ => ())
        list.render(cleared(-1f), 0, 0, 2, 1)(_ => ())
        list.render(cleared(Float.PositiveInfinity), 5, 2, 1, 1)(_ => ())
        list.render(cleared(Float.NaN), 6, 3, 1, 1)(_ => ())
      }
      val numbers = scope(scope(new ImageReader(scope(new ShadercCompiler))).read(image, 0, 0, 0, 0, 8, 4)).await()
      val first = numbers.firstBroken.nn
      assert(first.x == 5 && first.y == 2 && numbers.isBroken(6, 3) && !numbers.isBroken(4, 2))
      assert(numbers.spread(0) == NumberSpread(-1, 3, (28 * 3 - 2) / 30.0, 30))
      val painted = numbers.painted(_ / 3)
      def at(x: Int, y: Int): Seq[Int] = (0 until 4).map(channel => painted(4 * (8 * y + x) + channel) & 0xff)
      assert(at(5, 2) == Seq(255, 0, 255, 255) && at(0, 0) == Seq(0, 43, 0, 255) && at(3, 3) == Seq(255, 43, 0, 255))
    }
  }

  deviceTest("a depth of four samples is one channel, and what no shader reads says why") {
    withScope { scope =>
      val depth = scope(new VulkanImage(VulkanImageInfo("test/depth", VulkanFormat.D32Float, 8, 8, samples = 4, target = true)))
      device.queue.run("test/clear")(_.render(new VulkanRenderPass("test/depth", ArraySeq.empty, VulkanAttachment(depth.whole, VulkanLoad.ClearDepth(0.25f))))(_ => ()))
      val reader = scope(new ImageReader(scope(new ShadercCompiler)))
      val numbers = scope(reader.read(depth, 0, 0, 0, 0, 8, 8)).await()
      assert(numbers.channels == 1 && numbers.spread(0) == NumberSpread(0.25, 0.25, 0.25, 64))
      assert(numbers.painted(identity).take(4).map(_ & 0xff).toSeq == Seq(64, 64, 64, 255))
      val blank = scope(new VulkanImage(VulkanImageInfo("test/blank", VulkanFormat.Rgba8, 8, 8, target = true)))
      assert(intercept[IllegalStateException](reader.read(blank, 0, 0, 0, 0, 8, 8)).getMessage.nn.startsWith("test/blank: "))
    }
  }

  deviceTest("the next frame alone is recorded with what its passes use, and an observer of another stays") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/target", VulkanFormat.Rgba8, 8, 8, target = true)))
      val pass = new VulkanRenderPass("test/pass", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
      val frames = scope(new VulkanFrames)
      def frame(): Unit = {
        frames.await()
        frames.frame(_.render(pass)(_ => ()))
      }

      frame()
      val next = scope(new ObservedFrame(frames.history))
      var turns = 0
      while (next.ready == null && turns < 10) {
        frame()
        turns += 1
      }
      assert(turns < 5 && FrameGraph.of(next.ready.nn).text.contains("test/pass: nothing -> test/target"), FrameGraph.of(next.ready.nn).text)
      next.close()
      assert(device.queue.observer == null)
      VulkanTestObserver.during(FrameGraph.recorder) {
        new ObservedFrame(frames.history).close()
        assert(device.queue.observer eq FrameGraph.recorder)
      }
    }
  }

  deviceTest("two that wait at a time have a frame each, whichever of them is closed first, and the last one leaves nobody at the queue") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/target", VulkanFormat.Rgba8, 8, 8, target = true)))
      val pass = new VulkanRenderPass("test/pass", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
      val frames = scope(new VulkanFrames)
      def frame(): Unit = {
        frames.await()
        frames.frame(_.render(pass)(_ => ()))
      }

      for (isFirstClosedFirst <- Seq(true, false)) {
        frame()
        val first = new ObservedFrame(frames.history)
        frame()
        val second = new ObservedFrame(frames.history)
        val (gone, left) = if (isFirstClosedFirst) (first, second) else (second, first)
        gone.close()
        gone.close()
        for (_ <- 0 until 5 if left.ready == null) frame()
        val text = FrameGraph.of(left.ready.nn).text
        assert(text.contains("test/pass: nothing -> test/target"), text)
        left.close()
        assert(device.queue.observer == null)
      }
    }
  }
}
