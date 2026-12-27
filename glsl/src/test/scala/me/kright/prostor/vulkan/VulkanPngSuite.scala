package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.MemorySegment
import java.nio.file.Files
import javax.imageio.ImageIO

class VulkanPngSuite extends VulkanDeviceSuite {
  deviceTest("a layer of an image comes back from its png as it was, but for alpha; an older file is replaced, a folder is made") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("shown", VulkanFormat.Rgba8, width = 37, height = 21, layers = 2)))
      val file = VulkanTestPixels.file("png/noise")
      Files.deleteIfExists(file)
      Files.deleteIfExists(file.getParent)
      for (layer <- 0 to 1) {
        val view = image.view(layers = layer to layer)
        val texels = VulkanTestPictures.noise(view, seed = layer)
        VulkanTestPictures.upload(view, texels)
        VulkanPng.save(view, file)

        val expected = new VulkanTestPixels(37, 21, texels)
        val seen = ImageIO.read(file.toFile).nn
        assert(seen.getWidth == 37 && seen.getHeight == 21)
        for ((x, y) <- expected.all) {
          val rgb = seen.getRGB(x, y)
          assert(Seq(rgb >> 16 & 0xff, rgb >> 8 & 0xff, rgb & 0xff) == expected.rgba(x, y).take(3), s"at $x, $y of the layer $layer")
        }
      }
    }
  }

  deviceTest("refused by name: two layers, another format, bytes of another size") {
    withScope { scope =>
      val file = VulkanTestPixels.file("png/refused")
      def refusal(shown: VulkanImageInfo): String =
        intercept[IllegalArgumentException](VulkanPng.save(scope(new VulkanImage(shown)).whole, file)).getMessage.nn

      assert(refusal(VulkanImageInfo("eyes", VulkanFormat.Rgba8, 4, 4, layers = 2)).contains("not of 4x4x2 Rgba8"))
      assert(refusal(VulkanImageInfo("hdr", VulkanFormat.Rgba16Float, 4, 4)).contains("not of 4x4 Rgba16Float"))
      val short = intercept[IllegalArgumentException](VulkanPng.save(4, 4, MemorySegment.ofArray(new Array[Byte](63)), file)).getMessage.nn
      assert(short.contains("63 bytes for a png of 4 x 4 pixels"))
      assert(!Files.exists(file))
    }
  }
}
