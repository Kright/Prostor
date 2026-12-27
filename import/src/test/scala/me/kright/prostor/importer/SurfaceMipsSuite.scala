package me.kright.prostor.importer

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.util.Random

class SurfaceMipsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  private val up = Pixels.pack(128, 128, 255, 255)

  test("normals stay normalised, with x and y only") {
    val levels = MipChain.make(NormalMips(bumps(64, slope = 0.3, seed = 3), scale = 1))
    for (level <- levels; texel <- TestImages.texels(level)) {
      val x = Pixels.red(texel) / 127.5 - 1
      val y = Pixels.green(texel) / 127.5 - 1
      assert(x * x + y * y < 1)
      assert(Pixels.blue(texel) == 0 && Pixels.alpha(texel) == 255)
    }
  }

  test("the scale of a normal map multiplies its slopes") {
    val slope = 0.2
    val tilted = TestImages.make(4, 4)((_, _) => normal(slope, 0))
    val level = MipChain.make(NormalMips(tilted, scale = 2))(0)
    val x = Pixels.red(level(0, 0)) / 127.5 - 1
    assert(Math.abs(x + 2 * slope / Math.sqrt(1 + 4 * slope * slope)) < 0.02)
  }

  test("a flat normal map changes no roughness, however it is tilted") {
    val roughness = TestImages.make(61, 64)((x, y) => Pixels.pack(255, if (x < 30) 0 else (x * 64 + y) % 256, 0, 255))
    val plain = MipChain.make(SurfaceMips(roughness, 1, null, 1, null))
    for (tilted <- Seq(up, normal(0.3, 0), normal(-0.7, 0.4), normal(2, 3), normal(0.01, -0.02))) {
      val normals = NormalMips(TestImages.make(61, 64)((_, _) => tilted), scale = 0.7)
      MipChain.make(normals)
      val widened = MipChain.make(SurfaceMips(roughness, 1, null, 1, normals.variance))
      assert(widened.map(TestImages.texels) == plain.map(TestImages.texels))
    }
  }

  test("normals that cancel out make the surface as rough as can be") {
    val opposite = TestImages.make(2, 2)((x, _) => if (x == 0) Pixels.pack(255, 128, 128, 255) else Pixels.pack(0, 127, 127, 255))
    val normals = NormalMips(opposite, scale = 1)
    MipChain.make(normals)
    assert(Pixels.green(MipChain.make(SurfaceMips(null, 0.1, null, 1, normals.variance)).last(0, 0)) == 255)
  }

  for ((roughness, factor, slope) <- Seq((0.224, 1.0, 0.15), (0.448, 0.5, 0.15), (0.5, 1.0, 0.3), (1.0, 0.7, 0.15), (0.8, 0.4, 0.05))) {
    test(s"roughness $roughness × $factor over slopes of $slope becomes that of the sum of lobes") {
      val side = 128
      val bumpy = bumps(side, slope, seed = 5)
      val normals = NormalMips(bumpy, scale = 1)
      MipChain.make(normals)
      val surface = TestImages.make(side, side)((_, _) => Pixels.pack(255, Math.round(roughness * 255).toInt, 0, 255))
      val levels = MipChain.make(SurfaceMips(surface, factor, null, 1, normals.variance))

      val alpha = Math.pow(roughness * factor, 2)
      val expected = LobeSum(TestImages.texels(bumpy).map(slopesOf), alpha).widthOfBestLobe
      val actual = Math.pow(Pixels.green(levels.last(0, 0)) / 255.0, 2)
      info(f"α $alpha%.3f, the sum of lobes $expected%.3f, in the texel $actual%.3f")
      assert(Math.abs(actual / expected - 1) < 0.1)
      assert(actual > alpha)
      assert(Math.abs(Pixels.green(levels(0)(0, 0)) / 255.0 - roughness * factor) < 0.004)
    }
  }

  test("without a surface map one is made: rough by the factor, metallic by its factor alone, not occluded") {
    val normals = NormalMips(bumps(32, slope = 0.2, seed = 6), scale = 1)
    MipChain.make(normals)
    val levels = MipChain.make(SurfaceMips(null, 0.4, null, 1, normals.variance))
    assert(levels.size == 6)
    assert(TestImages.texels(levels(0)).forall(texel => TestImages.channels(texel) == Seq(255, 102, 255, 255)))
    assert(Pixels.green(levels.last(0, 0)) > 102)
  }

  test("occlusion is packed into red with its strength, and stretched to the size of the surface map") {
    val occlusion = TestImages.make(2, 2)((x, _) => if (x == 0) Pixels.pack(0, 9, 9, 255) else Pixels.pack(255, 9, 9, 255))
    val surface = TestImages.make(4, 4)((_, _) => Pixels.pack(77, 100, 200, 0))
    val first = MipChain.make(SurfaceMips(surface, 1, occlusion, occlusionStrength = 0.5, null))(0)
    assert((0 until 4).map(x => Pixels.red(first(x, 1))) == Seq(128, 159, 223, 255))
    assert(TestImages.texels(first).forall(texel => TestImages.channels(texel).tail == Seq(100, 200, 255)))
  }

  test("a factor that would spill into another channel is refused") {
    val surface = TestImages.make(2, 2)((_, _) => up)
    intercept[IllegalArgumentException](SurfaceMips(surface, 1.5, null, 1, null))
    intercept[IllegalArgumentException](SurfaceMips(surface, 1, surface, -0.1, null))
  }

  test("a surface map of half the size of the normal map is widened from its first level on") {
    val normals = NormalMips(bumps(64, slope = 0.3, seed = 8), scale = 1)
    MipChain.make(normals)
    val surface = TestImages.make(32, 32)((_, _) => Pixels.pack(255, 60, 0, 255))
    val halfSize = MipChain.make(SurfaceMips(surface, 1, null, 1, normals.variance))
    val fullSize = MipChain.make(SurfaceMips(TestImages.make(64, 64)((_, _) => Pixels.pack(255, 60, 0, 255)), 1, null, 1, normals.variance))
    assert(halfSize.map(TestImages.texels) == fullSize.tail.map(TestImages.texels))
  }

  private def bumps(side: Int, slope: Double, seed: Int): Pixels = {
    val random = Random(seed)
    TestImages.make(side, side)((_, _) => normal(random.nextGaussian() * slope, random.nextGaussian() * slope))
  }

  private def normal(slopeX: Double, slopeY: Double): Int = {
    val length = Math.sqrt(slopeX * slopeX + slopeY * slopeY + 1)
    Pixels.pack(byte(-slopeX / length), byte(-slopeY / length), byte(1 / length), 255)
  }

  private def byte(component: Double): Int = Math.round((component + 1) * 127.5).toInt

  private def slopesOf(texel: Int): (Double, Double) = {
    val z = Pixels.blue(texel) / 127.5 - 1
    ((1 - Pixels.red(texel) / 127.5) / z, (1 - Pixels.green(texel) / 127.5) / z)
  }
}
