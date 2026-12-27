package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.awt.image.BufferedImage
import java.awt.{Color, Font}
import java.lang.Float.floatToFloat16
import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Random

class PictureMipsSuite extends VulkanGlslSuite {
  /** a mip of one layer as 32-bit floats */
  private def floatsOf(scope: CloseableScope, image: VulkanImage, mip: Int, layer: Int = 0)(using VulkanDevice): MipLevel = {
    val view = image.view(mips = mip to mip, layers = layer to layer)
    val copy = scope(new VulkanImage(VulkanImageInfo("test/copy", VulkanFormat.Rgba32Float, image.info.widthAt(mip), image.info.heightAt(mip),
      layers = if (image.info.layers == 0) 0 else 1)))
    device.queue.run("test/copy")(_.blit(view, copy.whole, linear = false))
    MipLevel(copy.info.width, copy.info.height, PaintedPictures.floatsOf(copy.whole).map(_.toDouble))
  }

  private def upload(image: VulkanImage, level: MipLevel, layer: Int = 0)(using VulkanDevice): Unit = device.uploads.writeImage(image, layer = layer) { texels =>
    for (i <- level.texels.indices) texels.setAtIndex(ValueLayout.JAVA_SHORT, i, floatToFloat16(level.texels(i).toFloat))
  }

  private def noise(width: Int, height: Int, seed: Int): MipLevel = {
    val random = new Random(seed)
    MipLevel(width, height, Array.fill(width * height * 4)(random.nextDouble()))
  }

  private def largestError(found: MipLevel, expected: MipLevel): Double = {
    assert(found.width == expected.width && found.height == expected.height)
    found.texels.indices.map(i => Math.abs(found.texels(i) - expected.texels(i))).max
  }

  deviceTest("each texel of each mip is the mean of what is under it, of any size and in every layer") {
    withScope { scope =>
      val mips = scope(new PictureMips(glsl))
      for ((width, height, layers) <- ArraySeq((64, 32, 0), (201, 101, 2), (133, 75, 0), (7, 5, 1), (1, 9, 0), (3, 1, 0), (1, 1, 0))) {
        val image = scope(new VulkanImage(VulkanImageInfo(s"test/$width", VulkanFormat.Rgba16Float, width, height,
          mipLevels = VulkanImageInfo.fullMipLevels(width, height), layers = layers, target = true)))
        val painted = ArraySeq.tabulate(image.arrayLayers)(layer => noise(width, height, seed = 10 * width + layer))
        for ((level, layer) <- painted.zipWithIndex) upload(image, level, layer)
        device.queue.run("test/mips")(mips.fill(_, image))
        for ((level, layer) <- painted.zipWithIndex; (expected, mip) <- level.chain.zipWithIndex) {
          assert(largestError(floatsOf(scope, image, mip, layer), expected) < 4e-3, s"$width x $height, layer $layer, mip $mip")
        }
      }
    }
  }

  deviceTest("in B10G11R11F a mip is the nearest to the mean, so ten of them are no darker than the picture") {
    withScope { scope =>
      val mips = scope(new PictureMips(glsl))
      val picture = scope(new HdrPicture("test/packed", 1024, 512, samples = 1, colorFormat = VulkanFormat.B10G11R11Float, mips = true))
      val random = new Random(7)
      val colors = ArraySeq.fill(16)(Seq.fill(3)(random.between(0.01, 1.0)))

      def packed(color: Seq[Double]): Int = {
        val Seq(r, g, b) = color.map(light => floatToFloat16((light * (1 + 0.1 * random.nextDouble())).toFloat).toInt)
        r >> 4 | g >> 4 << 11 | b >> 5 << 22
      }

      device.uploads.writeImage(picture.resolved)(texels => for (i <- 0 until 1024 * 512) texels.setAtIndex(ValueLayout.JAVA_INT, i, packed(colors(i % 1024 / 64))))
      device.queue.run("test/mips")(mips.fill(_, picture.resolved))
      val ofPicture = floatsOf(scope, picture.resolved, mip = 0).chain
      for (mip <- 1 until 11) {
        val found = floatsOf(scope, picture.resolved, mip)
        def mean(level: MipLevel): Double = level.texels.indices.filter(_ % 4 != 3).map(level.texels(_)).sum / (level.width * level.height * 3)
        assert(Math.abs(mean(found) / mean(ofPicture(mip)) - 1) < 0.02, s"mip $mip")
        if (mip < 6) assert(largestError(found, ofPicture(mip)) < 0.016 * mip, s"mip $mip")
      }
    }
  }

  deviceTest("of a picture encoded for a screen light is averaged, not the code") {
    withScope { scope =>
      val mips = scope(new PictureMips(glsl))
      val noViews = ArraySeq.empty[VulkanFormat]
      val halfOfLight = SrgbCurve.fromLinear(0.5)
      // a copy into floats decodes by the format of the image
      for ((format, views, expected) <- ArraySeq((VulkanFormat.Rgba8Srgb, noViews, 0.5), (VulkanFormat.Rgba8, ArraySeq(VulkanFormat.Rgba8Srgb), halfOfLight), (VulkanFormat.Rgba8, noViews, 0.5))) {
        val image = scope(new VulkanImage(VulkanImageInfo("test/squares", format, 8, 8, mipLevels = 4, target = true, viewFormats = views)))
        device.uploads.writeImage(image)(texels => for (i <- 0 until 64) texels.setAtIndex(ValueLayout.JAVA_INT, i, if ((i + i / 8) % 2 == 0) -1 else 0xff000000))
        device.queue.run("test/mips")(mips.fill(_, image))
        for (mip <- 1 until 4) {
          val means = floatsOf(scope, image, mip).texels.toSeq.grouped(4).map(_(0)).toSeq
          assert(means.forall(mean => Math.abs(mean - expected) < 0.01), s"$format, $views")
        }
      }
    }
  }

  deviceTest("a picture drawn in a frame is read in the same frame at the size it is seen, and the next one has its own") {
    withScope { scope =>
      val mips = scope(new PictureMips(glsl))
      val lines = scope(new Lines(glsl))
      for (samples <- ArraySeq(1, 4)) {
        val picture = scope(new HdrPicture("test/live", 40, 20, samples = samples, mips = true))
        val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 1, aspect = 2), picture)
        val seen = for (height <- ArraySeq(0.0, 2.0, 4.0)) yield {
          lines.clear()
          for (i <- 0 until 9) lines.add(Pga3dPoint(-30, height + i, 10), Pga3dPoint(30, height + i, 10), LineColor.white)
          val smallest = scope(new VulkanReadback("test/smallest", 8))
          val drawn = scope(new VulkanReadback("test/drawn", picture.resolved.view(mips = 0 to 0).bytes))
          device.queue.run("test/frame") { list =>
            list.render(picture.cleared)(_ => ())
            lines.draw(list, viewpoint, picture)
            picture.resolve(list)
            mips.fill(list, picture.resolved)
            list.read(picture.resolved.view(mips = 5 to 5), smallest)
            list.read(picture.resolved.view(mips = 0 to 0), drawn)
          }
          def light(readback: VulkanReadback): Seq[Double] =
            readback.await().toArray(ValueLayout.JAVA_SHORT).toSeq.grouped(4).map(texel => java.lang.Float.float16ToFloat(texel(0)) / HdrPicture.white).toSeq
          val mean = light(drawn).sum / 800
          assert(Math.abs(light(smallest)(0) - mean) < 0.01 && mean > 0.1, s"$samples samples")
          mean
        }
        assert(seen.distinct.size == 3)
      }
    }
  }

  deviceTest("mips of a screen with text, above, beside those of the CPU, below; a chain of blits differs where a side is odd") {
    withScope { scope =>
      val mips = scope(new PictureMips(glsl))
      val screen = PictureMipsSuite.dashboard(width = 201, height = 101)
      val image = scope(new VulkanImage(VulkanImageInfo("test/screen", VulkanFormat.Rgba16Float, 201, 101, mipLevels = 8, target = true)))
      upload(image, screen)
      device.queue.run("test/mips")(mips.fill(_, image))
      val onDevice = ArraySeq.tabulate(8)(floatsOf(scope, image, _))
      device.queue.run("test/blits")(list => for (mip <- 1 until 8) list.blit(image.view(mips = mip - 1 to mip - 1), image.view(mips = mip to mip)))
      val byBlits = ArraySeq.tabulate(8)(floatsOf(scope, image, _))

      val rows = ArraySeq(onDevice, screen.chain, byBlits)
      val rgba = new Array[Byte](410 * 103 * 3 * 4)
      for ((row, r) <- rows.zipWithIndex) {
        var left = 0
        for (level <- row) {
          for (y <- 0 until level.height; x <- 0 until level.width; channel <- 0 until 3) {
            rgba(((103 * r + y) * 410 + left + x) * 4 + channel) = Math.round(255 * SrgbCurve.fromLinear(Math.clamp(level.texels((y * level.width + x) * 4 + channel), 0.0, 1.0))).toByte
          }
          left += level.width + 2
        }
      }
      new VulkanTestPixels(410, 309, rgba).save("mips")

      def errors(row: ArraySeq[MipLevel]): Seq[Double] = row.zip(screen.chain).map(largestError)
      info(f"the largest errors: ${errors(onDevice).max}%.4f, of blits ${errors(byBlits).max}%.4f")
      assert(errors(onDevice).max < 4e-3 && errors(byBlits).max > 0.2)
    }
  }
}


object PictureMipsSuite {
  /** white, green and red text of 11 points on black, linear light */
  def dashboard(width: Int, height: Int): MipLevel = {
    val image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val graphics = image.createGraphics()
    graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11))
    for (row <- 0 to height / 13) {
      graphics.setColor(ArraySeq(Color.WHITE, Color.GREEN, Color.RED)(row % 3))
      graphics.drawString("LAP 1:42.07 +0.31 FUEL 12.4 GEAR 4 SPEED 187 " * (1 + width / 250), -7 * row, 11 + 13 * row)
    }
    graphics.dispose()
    MipLevel(width, height, Array.tabulate(width * height * 4) { i =>
      if (i % 4 == 3) 1.0 else {
        val code = (image.getRGB(i / 4 % width, i / 4 / width) >> (16 - 8 * (i % 4)) & 255) / 255.0
        SrgbCurve.toLinear(code)
      }
    })
  }
}
