package me.kright.prostor.importer

import me.kright.prostor.importer.leaves.CutOutCoverage

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.util.Random

class MipChainSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  private val white = Pixels.pack(255, 255, 255, 255)
  private val black = Pixels.pack(0, 0, 0, 255)

  test("a chequer is averaged as light") {
    val levels = MipChain.make(ColorMips(TestImages.make(16, 16)((x, y) => if ((x + y) % 2 == 0) white else black), opaque = true))
    for (level <- levels.tail; texel <- TestImages.texels(level)) {
      assert(TestImages.channels(texel) == Seq(188, 188, 188, 255))
    }
  }

  test("data are averaged as numbers") {
    val levels = MipChain.make(DataMips(TestImages.make(16, 16)((x, y) => if ((x + y) % 2 == 0) white else 0)))
    for (level <- levels.tail; texel <- TestImages.texels(level)) {
      assert(TestImages.channels(texel) == Seq(128, 128, 128, 128))
    }
  }

  test("colours are weighted by alpha, and where all is transparent the colour stays") {
    val redLeaf = Pixels.pack(200, 10, 10, 255)
    val greenHole = Pixels.pack(0, 255, 0, 0)
    val mixed = MipChain.make(ColorMips(TestImages.make(8, 8)((x, y) => if ((x + y) % 2 == 0) redLeaf else greenHole), opaque = false))
    assert(TestImages.texels(mixed(1)).forall(texel => TestImages.channels(texel) == Seq(200, 10, 10, 128)))

    val empty = MipChain.make(ColorMips(TestImages.make(8, 8)((_, _) => greenHole), opaque = false))
    assert(empty.forall(TestImages.texels(_).forall(_ == greenHole)))
  }

  test("an opaque image loses its alpha and nothing else") {
    val image = TestImages.noise(32, 32, seed = 1)
    val first = MipChain.make(ColorMips(image, opaque = true))(0)
    assert(TestImages.texels(first) == TestImages.texels(image).map(_ | 0xFF000000))
  }

  test("sides that are not powers of two: each texel is the mean over its own part of the level before") {
    val random = Random(42)
    val sizes = Seq((5, 7), (7, 5), (1, 1), (1, 9), (9, 1), (2, 3), (640, 3)) ++ Seq.fill(40)((1 + random.nextInt(40), 1 + random.nextInt(40)))
    for ((width, height) <- sizes) {
      val image = TestImages.noise(width, height, seed = width * 100 + height)
      val levels = MipChain.make(DataMips(image))
      assert(levels.last.width == 1 && levels.last.height == 1)

      var expected: Array[Array[Seq[Double]]] = Array.tabulate(height, width)((y, x) => TestImages.channels(image(x, y)).map(_.toDouble))
      for (level <- levels) {
        assert(level.height == expected.length && level.width == expected(0).length)
        for (y <- 0 until level.height; x <- 0 until level.width; channel <- 0 until 4) {
          val value = TestImages.channels(level(x, y))(channel)
          assert(Math.abs(value - expected(y)(x)(channel)) < 0.501, s"$width × $height, at $x, $y of ${level.width} × ${level.height}")
        }
        expected = halved(expected)
      }
    }
  }

  test("cut-outs cover the same share in all levels down to 16 texels a side") {
    for ((threshold, count) <- Seq((0.5, 400), (0.3, 400), (0.5, 60), (0.75, 200))) {
      val levels = MipChain.make(ColorMips(TestImages.leaves(512, count, seed = 7), opaque = false))
      val coverage = CutOutCoverage(threshold)
      val before = levels.map(coverage.share)
      coverage.keep(levels)
      val shares = levels.map(coverage.share)
      info(f"threshold $threshold, $count leaves: ${shares.map(share => f"$share%.3f").mkString(" ")}, without: ${before.map(share => f"$share%.3f").mkString(" ")}")
      for (i <- levels.indices if levels(i).width >= 16) {
        assert(Math.abs(shares(i) - shares(0)) <= 0.01, s"level $i")
      }
      assert(before.zip(shares).exists((a, b) => Math.abs(a - b) > 0.02))
    }
  }

  test("a cut-out has no levels under 8 texels a side, a small one has its first alone") {
    for (((width, height), widths) <- Seq((256, 256) -> Seq(256, 128, 64, 32, 16, 8), (64, 16) -> Seq(64, 32), (4, 4) -> Seq(4))) {
      val levels = CutOutCoverage(0.5).keep(MipChain.make(ColorMips(Pixels.allocate(width, height), opaque = false)))
      assert(levels.map(_.width) == widths)
    }
  }

  test("cut-outs cover the same share when a sampler mixes their texels, be the leaves smaller than a texel") {
    for ((count, threshold) <- Seq((400, 0.5), (400, 0.3), (60, 0.5))) {
      val levels = MipChain.make(ColorMips(TestImages.leaves(256, count, seed = 11), opaque = false))
      CutOutCoverage(threshold).keep(levels)
      val shares = levels.map(shareOfPicture(_, threshold))
      info(f"threshold $threshold, $count leaves: ${shares.map(share => f"$share%.3f").mkString(" ")}")
      for (i <- levels.indices if levels(i).width >= 8) {
        assert(Math.abs(shares(i) - shares(0)) <= 0.03, s"level $i")
      }
    }
  }

  /** 64 samples a texel */
  private def shareOfPicture(level: Pixels, threshold: Double): Double = {
    def alpha(x: Int, y: Int): Double =
      Pixels.alpha(level(Math.clamp(x, 0, level.width - 1), Math.clamp(y, 0, level.height - 1))) / 255.0

    def there(sampleX: Int, sampleY: Int): Boolean = {
      val x = (sampleX + 0.5) / 8 - 0.5
      val y = (sampleY + 0.5) / 8 - 0.5
      val (left, top) = (Math.floor(x).toInt, Math.floor(y).toInt)
      val (right, down) = (x - left, y - top)
      val upper = alpha(left, top) * (1 - right) + alpha(left + 1, top) * right
      val lower = alpha(left, top + 1) * (1 - right) + alpha(left + 1, top + 1) * right
      upper * (1 - down) + lower * down >= threshold
    }

    val samples = for (y <- 0 until level.height * 8; x <- 0 until level.width * 8) yield there(x, y)
    samples.count(identity).toDouble / samples.size
  }

  private def halved(level: Array[Array[Seq[Double]]]): Array[Array[Seq[Double]]] = {
    val height = Math.max(level.length / 2, 1)
    val width = Math.max(level(0).length / 2, 1)
    Array.tabulate(height, width) { (y, x) =>
      val parts = for {
        (fromY, shareY) <- parts1d(y, height, level.length)
        (fromX, shareX) <- parts1d(x, width, level(0).length)
      } yield level(fromY)(fromX).map(_ * shareX * shareY)
      parts.reduce((a, b) => a.zip(b).map(_ + _))
    }
  }

  private def parts1d(i: Int, half: Int, size: Int): Seq[(Int, Double)] = {
    val ratio = size.toDouble / half
    for {
      from <- 0 until size
      overlap = Math.min(from + 1.0, (i + 1) * ratio) - Math.max(from.toDouble, i * ratio)
      if overlap > 1e-9
    } yield (from, overlap / ratio)
  }
}
