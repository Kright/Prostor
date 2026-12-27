package me.kright.prostor.scene

import me.kright.prostor.view.HdrTestPixels
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.{VulkanDevice, VulkanFeature}

import scala.collection.immutable.ArraySeq

class CutOutSuite extends MaterialSuite {
  private val side = 256
  private val fovY = 0.5
  /** the wall fills the picture and more */
  private val wallSide = 4.0
  private val distance = 3.0
  /** of the disc, in tiles */
  private val radius = 0.35

  /** a disc in each tile, whose alpha falls over four texels around `radius` */
  private def disc(using VulkanDevice): Material = {
    val texels = 128
    val image = RawImage("disc", texels, texels) { (x, y) =>
      val toCenter = Math.hypot((x + 0.5) / texels - 0.5, (y + 0.5) / texels - 0.5)
      val alpha = Math.clamp(0.5 + (radius - toCenter) * texels / 4, 0.0, 1.0)
      Math.round(255 * alpha).toInt << 24 | 0xffffff
    }
    val material = glowing("disc", MaterialState.CutOut(0.5)).copy(baseColorMap = TestParts.texture(image), doubleSided = true)
    ModelImport.prepare(Model(TestShapes.wall(1), material), _.run(), ImportSettings(compress = device.has(VulkanFeature.TextureCompressionBc))).root.parts(0).material
  }

  /** metres */
  private def tileOf(tilePixels: Double): Double = tilePixels / pixelsOfMetre(side, distance, fovY)

  for (samples <- ArraySeq(1, 4)) {
    deviceTest(s"a cut-out covers as much as its picture from near, where that is 64 pixels, to afar, where it is less than 2, $samples samples a pixel") {
      withDraws(dark) { draws =>
        val material = disc
        val area = Math.PI * radius * radius
        val shares = for (tilePixels <- ArraySeq(64.0, 37.3, 23.7, 16.1, 11.3, 8.1, 6.1, 4.7, 3.3, 2.6, 1.7)) yield {
          val wall = draws.thing(TestShapes.wall(wallSide, tiles = wallSide / tileOf(tilePixels)), material, ahead(distance))
          val seen = drawn(draws, cameraOf(side, side, fovY), side, side, samples, wall)
          val steps = seen.all.map((x, y) => seen.nits(x, y).r / glow * samples)
          assert(steps.forall(step => Math.abs(step - Math.round(step)) < 0.01))
          // whole tiles around the middle
          val half = (Math.floor(side / tilePixels / 2) * tilePixels).toInt
          val inside = seen.all.filter((x, y) => Math.abs(x + 0.5 - side / 2) < half && Math.abs(y + 0.5 - side / 2) < half)
          tilePixels -> inside.map((x, y) => seen.nits(x, y).r / glow).sum / inside.size
        }
        info(f"$area%.3f is there: ${shares.map((pixels, share) => f"$pixels: $share%.3f").mkString(", ")}")
        assert(shares.forall((_, share) => Math.abs(share - area) < 0.05))
      }
    }
  }

  deviceTest("near, each pixel of the edge has the samples that the disc covers, to one of four") {
    withDraws(dark) { draws =>
      val tilePixels = 200.0
      val wall = draws.thing(TestShapes.wall(tileOf(tilePixels)), disc, ahead(distance))
      val seen = drawn(draws, cameraOf(side, side, fovY), side, side, samples = 4, wall)
      val errors = seen.all.map { (x, y) =>
        val finer = 8
        val inDisc = for (i <- 0 until finer; k <- 0 until finer) yield {
          if (Math.hypot(x + (i + 0.5) / finer - side / 2, y + (k + 0.5) / finer - side / 2) < radius * tilePixels) 1.0 else 0.0
        }
        Math.abs(seen.nits(x, y).r / glow - inDisc.sum / inDisc.size)
      }
      info(s"the largest is ${errors.max}")
      assert(errors.max < 0.26)
      assert(seen.all.count((x, y) => seen.nits(x, y).r > 0.1 * glow && seen.nits(x, y).r < 0.9 * glow) > 300)
    }
  }

  deviceTest("what is behind a hole is seen, a surface that is cut nowhere has none, one below its threshold is not there") {
    withDraws(dark) { draws =>
      val red = glowing("red", MaterialState.CutOut(0.5), color = LinearColor(1, 0, 0))
      val green = glowing("green", color = LinearColor(0, 1, 0))
      val behind = draws.thing(TestShapes.wall(8), green, ahead(5))

      def middle(material: Material): (Double, Double) = {
        val seen: HdrTestPixels = drawn(draws, cameraOf(32, 32), 32, 32, samples = 4, draws.thing(TestShapes.wall(8), material, ahead(4)), behind)
        val nits = seen.nits(16, 16)
        (nits.r / glow, nits.g / glow)
      }

      def alpha(byte: Int): Texture = TestShapes.plain(s"alpha $byte", 255, 255, 255, alpha = byte)

      assert(middle(red.copy(baseColorMap = alpha(128)))._1 > 0.999)
      assert(middle(red.copy(baseColorMap = alpha(126)))._2 > 0.999)
      assert(middle(red.copy(opacity = 0.5))._1 > 0.999)
      assert(middle(red.copy(baseColorMap = alpha(200), opacity = 0.6))._2 > 0.999)
      assert(middle(red.copy(state = MaterialState.CutOut(0), opacity = 0))._1 > 0.999)
    }
  }
}
