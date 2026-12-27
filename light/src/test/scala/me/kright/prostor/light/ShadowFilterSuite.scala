package me.kright.prostor.light

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** a `ShadowPlace` and how it is asked */
final case class AskedShadow(sampling: ShadowSampling, map: GpuTexture, side: Float, leastX: Float, leastY: Float, endX: Float, endY: Float,
                             x: Float, y: Float, depth: Float, slopeX: Float, slopeY: Float, width: Float) derives GpuStruct

class ShadowFilterSuite extends GlslDeviceSuite {
  private val side = 64
  /** as in a map of the sun: 16 384 texels deep */
  private val widthOfSun = 1.0 / 16384
  /** taps blend their texels by 8 bits */
  private val blending = 0.01

  private val tents = ArraySeq(ShadowFilter.Hardware, ShadowFilter.Tent5, ShadowFilter.Tent7)
  /** as the sun is asked for when its shadows have a penumbra */
  private val withPenumbra = new GlslPiece("penumbra", ArraySeq.empty, LightGlsl.penumbra.text, LightGlsl.shadowFilter)

  private def shares(asked: ArraySeq[AskedShadow], filter: GlslPiece = withPenumbra)(using VulkanDevice): ArraySeq[Float] = {
    val place = "ShadowPlace(from.map, from.side, vec4(from.leastX, from.leastY, from.endX, from.endY), vec2(from.x, from.y), from.depth, " +
      "vec2(from.slopeX, from.slopeY), from.width)"
    answers(asked, s"vec4(sunLit(from.sampling, $place), 0.0, 0.0, 0.0)", filter).map(_.x)
  }

  /** @param depth of a texel by its column and row, 0 to 1 */
  private def map(scope: CloseableScope)(depth: (Int, Int) => Double)(using device: VulkanDevice): GpuTexture = {
    val image = scope(new VulkanImage(VulkanImageInfo("test/map", VulkanFormat.D16, side, side)))
    device.uploads.writeImage(image) { texels =>
      for (y <- 0 until side; x <- 0 until side) {
        texels.setAtIndex(ValueLayout.JAVA_SHORT, y * side + x, Math.round(Math.clamp(depth(x, y), 0.0, 1.0) * FlatDepth.steps).toShort)
      }
    }
    image.whole.texture
  }

  private def ask(filter: ShadowFilter, map: GpuTexture, x: Double, y: Double, depth: Double = 0.5, slopeX: Double = 0, slopeY: Double = 0,
                  least: (Int, Int) = (0, 0), end: (Int, Int) = (side, side), width: Double = widthOfSun, bias: ShadowBias = ShadowBias())(using VulkanDevice): AskedShadow = {
    AskedShadow(ShadowSampling.of(filter, bias), map, side.toFloat, least._1.toFloat, least._2.toFloat, end._1.toFloat, end._2.toFloat,
      x.toFloat, y.toFloat, depth.toFloat, slopeX.toFloat, slopeY.toFloat, width.toFloat)
  }

  /** the sum of the tent over all texels, those beyond the edge are as the last ones
   *
   * @param isLit a texel by its column and row */
  private def plainSum(asked: AskedShadow, filter: ShadowFilter)(isLit: (Int, Int) => Boolean): Double = {
    val row = filter match {
      case ShadowFilter.Hardware => ArraySeq(1)
      case ShadowFilter.Tent5 => ArraySeq(1, 3, 4, 3, 1)
      case _ => ArraySeq(1, 5, 12, 16, 12, 5, 1)
    }
    val radius = row.size / 2

    def tent(distance: Double): Double = {
      def at(i: Int): Double = if (Math.abs(i) <= radius) row(i + radius).toDouble / row.sum else 0
      val below = Math.floor(distance).toInt
      at(below) * (below + 1 - distance) + at(below + 1) * (distance - below)
    }

    val (middleX, middleY) = (Math.floor(asked.x).toInt, Math.floor(asked.y).toInt)
    (for (y <- middleY - 5 to middleY + 5; x <- middleX - 5 to middleX + 5) yield {
      val weight = tent(x + 0.5 - asked.x) * tent(y + 0.5 - asked.y)
      val isThere = isLit(Math.clamp(x, asked.leastX.toInt, asked.endX.toInt - 1), Math.clamp(y, asked.leastY.toInt, asked.endY.toInt - 1))
      if (isThere) weight else 0.0
    }).sum
  }

  private def largestError(filter: ShadowFilter, asked: ArraySeq[AskedShadow])(isLit: (Int, Int) => Boolean)(using VulkanDevice): Double =
    asked.zip(shares(asked)).map((one, share) => Math.abs(share - plainSum(one, filter)(isLit))).max

  deviceTest("a tent sums to 1 at any part of a texel: all of the light or none") {
    withScope { scope =>
      val random = new Random(1)
      val (light, dark) = (map(scope)((_, _) => 0), map(scope)((_, _) => 1))
      for (filter <- ShadowFilter.values) {
        val places = ArraySeq.tabulate(33)(i => 20 + i / 32.0) ++ ArraySeq.fill(3000)(random.between(0.0, 64.0))
        assert(shares(places.map(x => ask(filter, light, x, places(random.nextInt(places.size))))).forall(share => Math.abs(share - 1) < 1e-6), filter)
        assert(shares(places.map(x => ask(filter, dark, x, places(random.nextInt(places.size))))).forall(_ == 0), filter)
      }
    }
  }

  deviceTest("a tent is the plain sum of its texels, over noise, and they differ") {
    withScope { scope =>
      val random = new Random(2)
      val lit = Array.fill(side * side)(random.nextBoolean())
      val noise = map(scope)((x, y) => if (lit(y * side + x)) 0.4 else 0.6)
      val places = ArraySeq.fill(4000)((random.between(0.0, 64.0), random.between(0.0, 64.0)))
      for (filter <- tents) {
        val error = largestError(filter, places.map((x, y) => ask(filter, noise, x, y)))((x, y) => lit(y * side + x))
        info(s"$filter: $error")
        assert(error < blending)
      }
    }
  }

  deviceTest("no texel past the edge of a tile is read, from its corners, its borders and from beyond them") {
    withScope { scope =>
      val random = new Random(3)
      val (least, end) = ((16, 32), (32, 48))
      for (isLitOutside <- ArraySeq(true, false)) {
        val lit = Array.tabulate(side * side) { i =>
          if (i % side >= 16 && i % side < 32 && i / side >= 32 && i / side < 48) random.nextBoolean() else isLitOutside
        }
        val noise = map(scope)((x, y) => if (lit(y * side + x)) 0.4 else 0.6)
        val steps = ArraySeq(-3.0, -0.5, 0.0, 0.25, 0.5, 0.75, 1.0, 1.5, 2.3, 3.9, 8.0, 12.1, 14.5, 15.0, 15.5, 15.7, 16.0, 17.2)
        for (filter <- tents) {
          val asked = for (x <- steps; y <- steps) yield ask(filter, noise, 16 + x, 32 + y, least = least, end = end)
          assert(largestError(filter, asked)((x, y) => lit(y * side + x)) < blending, filter)
        }
      }
    }
  }

  deviceTest("a torus is read across its sides, and not across the seam where the farthest texels meet") {
    withScope { scope =>
      val random = new Random(4)
      val lit = Array.fill(side * side)(random.nextBoolean())
      val noise = map(scope)((x, y) => if (lit(y * side + x)) 0.4 else 0.6)
      val (least, end) = ((-24, 104), (40, 168))
      for (filter <- tents) {
        val asked = ArraySeq.fill(3000)(ask(filter, noise, random.between(-24.0, 40.0), random.between(104.0, 168.0), least = least, end = end)) ++
          ArraySeq.fill(500)(ask(filter, noise, random.between(-24.0, -20.0), random.between(165.0, 168.0), least = least, end = end))
        assert(largestError(filter, asked)((x, y) => lit(Math.floorMod(y, side) * side + Math.floorMod(x, side))) < blending, filter)
      }
    }
  }

  /** a plane whose depth changes so much a texel, asked at its own places in a tile up to its edges */
  private def onPlane(scope: CloseableScope, filter: ShadowFilter, slopeX: Double, slopeY: Double, above: Double, random: Random, width: Double, bias: ShadowBias = ShadowBias())
                     (using VulkanDevice): ArraySeq[Float] = {
    def depth(x: Double, y: Double): Double = 0.5 + (x - 32) * slopeX + (y - 32) * slopeY
    val plane = map(scope)((x, y) => depth(x + 0.5, y + 0.5) + above)
    shares(ArraySeq.fill(600) {
      val (x, y) = (random.between(20.0, 44.0), random.between(20.0, 44.0))
      ask(filter, plane, x, y, depth(x, y), slopeX, slopeY, least = (20, 20), end = (44, 44), width = width, bias = bias)
    })
  }

  deviceTest("a plane of up to 100 texels a texel has no shadow on itself, at the edges of a tile too; what is over it by little more than a texel's rise casts whole") {
    withScope { scope =>
      val random = new Random(5)
      for (filter <- ShadowFilter.values; width <- ArraySeq(widthOfSun, widthOfSun / 64);
           steepness <- ArraySeq(0.0, 0.3, 1.0, 5.0, 15.0, 40.0, 99.9); _ <- 0 until 4) {
        val turn = random.between(0.0, 2 * Math.PI)
        val (slopeX, slopeY) = (steepness * width * Math.cos(turn), steepness * width * Math.sin(turn))
        val itself = onPlane(scope, filter, slopeX, slopeY, above = 0, random, width)
        assert(itself.min > 1 - 1e-5, s"$filter, $steepness texels of $width a texel at $turn")
        val allowed = (0.35 + 0.05 * steepness) * width + 3.5 / FlatDepth.steps + Math.abs(slopeX) + Math.abs(slopeY)
        assert(onPlane(scope, filter, slopeX, slopeY, above = allowed, random, width).max < 1e-5, s"$filter, $steepness texels of $width a texel at $turn")
      }
    }
  }

  deviceTest("what is over a plane by less than its bias casts no shadow on it, by more it does; each part of the bias counts by itself") {
    withScope { scope =>
      val random = new Random(6)
      val slope = 3 * widthOfSun
      for (filter <- ShadowFilter.values; (bias, allowed) <- Seq(ShadowBias(20, 0, 0) -> 30.0 / FlatDepth.steps, ShadowBias(0, 20, 0) -> 7 * widthOfSun, ShadowBias(0, 0, 60) -> 3 * slope)) {
        assert(onPlane(scope, filter, slope, 0, above = allowed - 1.0 / FlatDepth.steps, random, widthOfSun, bias).min > 1 - 1e-5, s"$filter $bias")
        assert(onPlane(scope, filter, slope, 0, above = allowed + 2 * slope + 1.0 / FlatDepth.steps, random, widthOfSun, bias).max < 1e-5, s"$filter $bias")
      }
    }
  }

  deviceTest("a plane along the light is dark behind what stands far before it, and lit where nothing does") {
    withScope { scope =>
      val (dark, light) = (map(scope)((_, _) => 0.6), map(scope)((_, _) => 0.4))
      for (filter <- ShadowFilter.values; slope <- ArraySeq(1.0, 1e6, 1e15)) {
        def found(map: GpuTexture): ArraySeq[Float] = shares(ArraySeq.tabulate(100)(i => ask(filter, map, 28 + i * 0.04, 20.3, slopeX = slope, slopeY = -slope)))
        assert(found(dark).forall(_ == 0) && found(light).forall(_ > 0.9999), s"$filter $slope")
      }
    }
  }

  deviceTest("at the ends of the depth: what is pressed onto the near side casts, a place before it is lit, one past the far side is lit where nothing is") {
    withScope { scope =>
      val (near, nothing, little) = (map(scope)((_, _) => 1), map(scope)((_, _) => 0), map(scope)((_, _) => 5.0 / FlatDepth.steps))
      for (filter <- ShadowFilter.values) {
        def share(map: GpuTexture, depth: Double, slope: Double = 0): Float = shares(ArraySeq(ask(filter, map, 30.3, 31.6, depth, slope, -slope))).head
        for (depth <- ArraySeq(0.9998, 0.5, 0.0, -2.0)) assert(share(near, depth) == 0, s"$filter $depth")
        for (depth <- ArraySeq(1.0, 1.0001, 7.0)) assert(share(near, depth) > 0.9999, s"$filter $depth")
        for (depth <- ArraySeq(-9.0, -0.001, 0.0, 0.5, 1.0, 3.0); slope <- ArraySeq(0, 5 * widthOfSun)) assert(share(nothing, depth, slope) > 0.9999, s"$filter $depth")
        for (depth <- ArraySeq(-9.0, 0.0)) assert(share(little, depth) == 0, s"$filter $depth")
      }
    }
  }

  deviceTest("a penumbra is as wide as the way from what casts, between 2 texels and 15, and dark and lit beside it") {
    withScope { scope =>
      // a half plane, dark to the left
      for ((above, radius) <- Seq(0.001 -> 2.0, 0.05 -> 3.81, 0.1 -> 7.62, 0.15 -> 11.43, 0.4 -> 15.0)) {
        val edge = map(scope)((x, _) => if (x < 32) 0.5 + above else 0)
        val found = shares(ArraySeq.tabulate(400)(i => ask(ShadowFilter.Penumbra, edge, 12 + 0.1 * i, 31.7)))
        val x = found.indices.map(i => 12 + 0.1 * i - 32)
        for ((share, off) <- found.zip(x)) {
          val inDisc = Math.clamp(off / radius, -1.0, 1.0)
          val expected = 0.5 + (inDisc * Math.sqrt(1 - inDisc * inDisc) + Math.asin(inDisc)) / Math.PI
          assert(Math.abs(share - expected) < 0.1, s"$above, $off: $share")
        }
        assert(found.sliding(2).forall(pair => pair(1) > pair(0) - 0.01), above)
      }
    }
  }

  deviceTest("a spot of light smaller than its penumbra is whole, though all the search around it is dark") {
    withScope { scope =>
      val radius = 3.5
      val spot = map(scope)((x, y) => if (Math.hypot(x + 0.5 - 32, y + 0.5 - 32) < radius) 0 else 0.9)
      val columns = 200
      val found = shares(ArraySeq.tabulate(columns * columns)(i => ask(ShadowFilter.Penumbra, spot, 22 + 0.1 * (i % columns), 22 + 0.1 * (i / columns), depth = 0.4)))
      val jumps = found.indices.filter(_ % columns > 0).map(i => Math.abs(found(i) - found(i - 1)))
      val expected = (radius / 15) * (radius / 15)
      assert(jumps.max < 0.5 * expected, s"by ${jumps.max} of $expected")
      assert(Math.abs(found(100 * columns + 100) / expected - 1) < 0.5)
    }
  }

  deviceTest("a penumbra reads no texel past the edge of a tile") {
    withScope { scope =>
      val random = new Random(7)
      val lit = Array.fill(side * side)(random.nextBoolean())
      val found = for (outside <- ArraySeq(0.0, 1.0)) yield {
        val noise = map(scope)((x, y) => if (x >= 16 && x < 48 && y >= 16 && y < 48) (if (lit(y * side + x)) 0.4 else 0.6) else outside)
        shares(ArraySeq.tabulate(900)(i => ask(ShadowFilter.Penumbra, noise, 16.1 + i % 30 * 1.07, 16.1 + i / 30 * 1.07, least = (16, 16), end = (48, 48))))
      }
      assert(found(0) == found(1) && found(0).toSet.size > 100)
    }
  }

  deviceTest("without its text a penumbra is the widest tent") {
    withScope { scope =>
      val random = new Random(8)
      val noise = map(scope)((_, _) => if (random.nextBoolean()) 0.4 else 0.6)
      val places = ArraySeq.fill(1000)((random.between(0.0, 64.0), random.between(0.0, 64.0)))
      def found(filter: ShadowFilter, by: GlslPiece): ArraySeq[Float] = shares(places.map((x, y) => ask(filter, noise, x, y)), by)
      assert(found(ShadowFilter.Penumbra, LightGlsl.sunFilter) == found(ShadowFilter.Tent7, LightGlsl.sunFilter) && found(ShadowFilter.Penumbra, withPenumbra) != found(ShadowFilter.Tent7, withPenumbra))
    }
  }

  test("the numbers a shader reads for the filters stay") {
    assert(ShadowFilter.values.map(_.ordinal).toSeq == Seq(0, 1, 2, 3) && ShadowFilter.values.toSeq == Seq(ShadowFilter.Hardware, ShadowFilter.Tent5, ShadowFilter.Tent7, ShadowFilter.Penumbra))
  }
}
