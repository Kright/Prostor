package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestPictures.*
import org.lwjgl.vulkan.VK10.{VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, VK_IMAGE_USAGE_STORAGE_BIT}
import org.lwjgl.vulkan.VK13.VK_FORMAT_FEATURE_2_STORAGE_WRITE_WITHOUT_FORMAT_BIT

import java.lang.foreign.ValueLayout
import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.ArraySeq

class VulkanImageSuite extends VulkanDeviceSuite {
  private val sizes = Seq((1, 1), (3, 5), (13, 7), (16, 16), (130, 66))

  deviceTest("a picture of every format, with mips and layers and of any size, goes up and comes back the same") {
    withScope { scope =>
      for (format <- VulkanFormat.values; ((width, height), i) <- sizes.zipWithIndex; layers <- Seq(0, 3)) {
        val info = VulkanImageInfo(s"test/$format", format, width, height, VulkanImageInfo.fullMipLevels(width, height), layers)
        val image = scope(new VulkanImage(info))
        val texels = noise(image.whole, seed = i)
        upload(image.whole, texels)
        val found = if (format == VulkanFormat.D16) image.whole.mips.flatMap(mip => read(image.view(mips = mip to mip))).toArray else read(image.whole)
        assert(isSame(found, texels), image.shape)
      }
    }
  }

  test("a grey picture is for sampling alone") {
    val grey = VulkanImageInfo("test/image", VulkanFormat.R16Float, 4, 4, grey = true)
    intercept[IllegalArgumentException](grey.copy(target = true))
    intercept[IllegalArgumentException](grey.copy(storage = true))
  }

  deviceTest("a part of a picture comes back alone, and a new write into it changes nothing else") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Bc7Srgb, 21, 10, mipLevels = 5, layers = 4)))
      upload(image.whole, noise(image.whole, seed = 1))
      val part = image.view(mips = 1 to 2, layers = 2 to 3)
      val before = image.view(mips = 0 to 0)
      val beforeTexels = read(before)
      val texels = noise(part, seed = 2)
      upload(part, texels)
      assert(isSame(read(part), texels) && isSame(read(before), beforeTexels))
      assert(isSame(read(image.view(mips = 2 to 2, layers = 3 to 3)), texels.takeRight(image.levelBytes(2).toInt)))
    }
  }

  deviceTest("threads make pictures, fill and close them with no frame, while the owner only flushes") {
    val loading = new AtomicInteger(2)
    val threads = for (t <- 0 until 2) yield new VulkanTestThread(s"loader $t")({
      try {
        for (round <- 0 until 100) {
          val image = new VulkanImage(VulkanImageInfo(s"test/loader $t", VulkanFormat.Bc7, 1 + round, 9, mipLevels = 1 + round % 2))
          val texels = noise(image.whole, seed = round)
          upload(image.whole, texels)
          upload(image.whole, texels).await()
          image.close()
        }
      } finally loading.decrementAndGet()
    })
    while (loading.get() > 0) {
      device.queue.flush()
      Thread.onSpinWait()
    }
    threads.foreach(_.join())
    device.queue.flush()
    assert(device.lifetimes.waitingCount == 0 && device.lifetimes.oldest == null)
  }

  deviceTest("a picture closed before anything of it was sent outlives its copies, one never written too") {
    val written = new VulkanImage(VulkanImageInfo("test/written", VulkanFormat.Rgba8, 8, 8))
    val empty = new VulkanImage(VulkanImageInfo("test/empty", VulkanFormat.Rgba8, 8, 8))
    upload(written.whole, noise(written.whole, seed = 1))
    written.close()
    empty.close()
    device.lifetimes.collect()
    assert(device.lifetimes.waitingCount == 2 && device.lifetimes.oldest.nn == "uploads")
    device.queue.flush().await()
    assert(device.lifetimes.waitingCount == 0 && device.lifetimes.oldest == null)
  }

  deviceTest("the memory is counted and given back, the shape is told") {
    val before = device.allocator.heaps.map(_.ownBytes).sum
    val image = new VulkanImage(VulkanImageInfo("test/atlas", VulkanFormat.Rgba16Float, 1920, 1080, layers = 2, target = true))
    assert(image.allocatedBytes >= 1920L * 1080 * 8 * 2 && image.shape == "1920x1080x2 Rgba16Float")
    assert(device.allocator.heaps.map(_.ownBytes).sum == before + image.allocatedBytes)
    image.close()
    device.queue.flush().await()
    assert(device.allocator.heaps.map(_.ownBytes).sum == before)
  }

  deviceTest("every format but the compressed is drawn into, with four samples too, and is a storage image where the device can") {
    withScope { scope =>
      for (format <- VulkanFormat.values) {
        val target = VulkanImageInfo(s"test/$format", format, 64, 64, target = true)
        if (format.isCompressed) {
          assert(intercept[VulkanException](new VulkanImage(target)).getMessage == s"test/$format: $device has no images of $format to draw into")
        } else {
          scope(new VulkanImage(target))
          scope(new VulkanImage(target.copy(samples = 4)))
        }

        val storage = VulkanImageInfo(s"test/$format", format, 64, 64, storage = true)
        if ((format.featuresOn(device.physical) & VK_FORMAT_FEATURE_2_STORAGE_WRITE_WITHOUT_FORMAT_BIT) != 0) {
          assert((scope(new VulkanImage(storage)).usage & VK_IMAGE_USAGE_STORAGE_BIT) != 0)
        } else {
          assert(intercept[VulkanException](new VulkanImage(storage)).getMessage ==
            s"test/$format: $device has no storage images of $format that are written without a format")
        }
      }
    }
  }

  deviceTest("views are the whole, a part, another format of the same texels; that of a storage image leaves out what its format cannot") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 9, 5, mipLevels = 4, layers = 3,
        target = true, storage = true, viewFormats = ArraySeq(VulkanFormat.Rgba8Srgb))))
      assert((image.usage & VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT) != 0)
      assert(image.whole.mips == (0 until 4) && image.whole.layers == (0 until 3) && image.whole.toString == "test/image")
      val part = image.view(mips = 1 to 2, layers = 2 to 2, format = VulkanFormat.Rgba8Srgb)
      assert(part.toString == "test/image (mips 1..2, layers 2..2) as Rgba8Srgb" && part.handle != image.whole.handle)
      assert((part.width, part.height, part.bytes) == (4, 2, 4L * (4 * 2 + 2 * 1)))
      assert(part.overlaps(image.whole) && !part.overlaps(image.view(layers = 0 to 1)) && !part.overlaps(image.view(mips = 3 to 3)))
    }
  }

  deviceTest("an image that cannot be is refused by its label") {
    val good = VulkanImageInfo("test/image", VulkanFormat.Rgba8, 64, 64)
    def refused(info: => VulkanImageInfo): String = intercept[IllegalArgumentException](info).getMessage
    assert(refused(good.copy(width = 0)).contains("test/image: an image of 0 x 64, 0 layers"))
    assert(refused(good.copy(mipLevels = 8)).contains("test/image: 8 mips of 64 x 64"))
    assert(refused(good.copy(mipLevels = 2, samples = 4)).contains("test/image: an image of 4 samples has one mip"))
    assert(refused(good.copy(viewFormats = ArraySeq(VulkanFormat.Rg8))).contains("test/image: a view of Rg8 into an image of Rgba8"))
    assert(refused(good.copy(viewFormats = ArraySeq(VulkanFormat.D32Float))).contains("test/image"))

    def lacking(info: VulkanImageInfo): String = intercept[VulkanException](new VulkanImage(info)).getMessage
    assert(lacking(good.copy(width = 1 << 20)).startsWith("test/image: 1048576x64 Rgba8, and the largest of"))
    assert(lacking(good.copy(samples = 3)) == s"test/image: $device has no images of Rgba8 with 3 samples")
    assert(lacking(good.copy(samples = 64)) == s"test/image: $device has no images of Rgba8 with 64 samples")
    assert(intercept[IllegalArgumentException](new VulkanImage(good.copy(label = "/test"))).getMessage.contains("/test"))
    assert(device.lifetimes.live.isEmpty)
  }

  cardTest("a device without block compression refuses its formats by the name of the feature") { card =>
    val device = new VulkanDevice(card.instance, VulkanNeeds(without = Set(VulkanFeature.TextureCompressionBc)), card)
    val refused = intercept[VulkanException](new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Bc7, 4, 4))(using device))
    assert(refused.getMessage == s"test/image: $card has no images of Bc7, ask device.has(VulkanFeature.TextureCompressionBc) first")
    device.close()
    card.instance.messages.throwKept()
  }

  deviceTest("a view or an upload that does not fit, or of a closed image, is refused by the label and leaves nothing") {
    val image = new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 8, 8, mipLevels = 2, layers = 2))
    val samples = new VulkanImage(VulkanImageInfo("test/samples", VulkanFormat.Rgba8, 8, 8, samples = 4, target = true))
    device.queue.flush().await()
    def refused(use: => Any): String = intercept[IllegalArgumentException](use).getMessage
    assert(refused(image.view(mips = 1 to 2)).contains("of test/image, which has 2 mips"))
    assert(refused(image.view(layers = 2 to 2)).contains("of test/image, which has 2 layers"))
    assert(refused(image.view(layers = 0 until 0)).contains("of test/image"))
    assert(refused(image.view(format = VulkanFormat.Rgba8Srgb)).contains("a view of test/image as Rgba8Srgb"))
    assert(refused(device.uploads.writeImage(image, mip = 2)(_ => ())).contains("an upload into mip 2 of layer 0 of test/image, 8x8x2 Rgba8, 2 mips"))
    assert(refused(device.uploads.writeImage(image, layer = -1)(_ => ())).contains("layer -1 of test/image"))
    assert(refused(device.uploads.writeImage(samples)(_ => ())).contains("an upload into test/samples, which has 4 samples"))
    intercept[IndexOutOfBoundsException](device.uploads.writeImage(image, mip = 1)(_.set(ValueLayout.JAVA_BYTE, 4 * 4 * 4, 1.toByte)))

    image.close()
    samples.close()
    assert(intercept[IllegalStateException](image.view()).getMessage == "a view of test/image, which is closed")
    assert(intercept[IllegalStateException](device.uploads.writeImage(image)(_ => ())).getMessage == "an upload into test/image, which is closed")
    assert(device.uploads.isEmpty && device.lifetimes.oldest == null)
  }
}
