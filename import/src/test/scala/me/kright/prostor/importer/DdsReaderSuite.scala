package me.kright.prostor.importer

import me.kright.prostor.importer.files.{BlockUnpacker, DdsReader, ImageDecoder}
import me.kright.prostor.model.{TexelFormat, TexelImage}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import scala.util.Random

class DdsReaderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private def read(file: Array[Byte]): TexelImage = DdsReader.read("wall", MemorySegment.ofArray(file), srgb = true)

  for ((name, format) <- Seq("dxt1" -> TexelFormat.Bc1, "dxt3" -> TexelFormat.Bc2, "dxt5" -> TexelFormat.Bc3)) {
    test(s"a file that Pillow writes as $name is read as Pillow reads it, to one step of 255") {
      val image = read(TestImages.bytes(s"blocks/$name.dds"))
      assert((image.width, image.height, image.format, image.levels.size) == (40, 24, format, 1))
      val texels = BlockUnpacker.unpack(image.levels(0), format, 40, 24)
      val expected = ImageDecoder.decode(TestImages.encoded(s"blocks/$name-by-pillow.png"))
      assert(TestImages.texels(texels).zip(TestImages.texels(expected)).forall { (ours, theirs) =>
        TestImages.channels(ours).zip(TestImages.channels(theirs)).forall((a, b) => Math.abs(a - b) <= 1)
      })
    }
  }

  for ((format, codes) <- Seq(TexelFormat.Bc1 -> Seq(0, 71, 72), TexelFormat.Bc2 -> Seq(0, 74, 75), TexelFormat.Bc3 -> Seq(0, 77, 78),
    TexelFormat.Bc5 -> Seq(0, 83), TexelFormat.Bc7 -> Seq(98, 99)); dxgi <- codes) {
    test(s"every level comes out as it lies in the file, $format, DXGI format $dxgi") {
      for ((width, height) <- Seq((64, 64), (30, 7), (1, 1))) {
        val image = TestImages.blocks(width, height, format, srgb = false)
        ModelAssertions.assertSameImage(DdsReader.read(image.name, MemorySegment.ofArray(DdsBytes.of(image, dxgi)), srgb = false), image, s"$width × $height")
      }
    }
  }

  test("bytes after the last level are left, a count of 0 levels is 1") {
    val file = DdsBytes.of(TestImages.blocks(16, 16, TexelFormat.Bc1, srgb = false))
    ByteBuffer.wrap(file).order(LITTLE_ENDIAN).putInt(28, 0)
    assert(read(file ++ file).levels.map(_.byteSize) == Seq(128))
  }

  test("each lie of a header is refused by its name") {
    val image = TestImages.blocks(16, 16, TexelFormat.Bc3, srgb = false)
    val old = DdsBytes.of(image)
    val dx10 = DdsBytes.of(image, dxgi = 77)
    for ((file, problem, spoil) <- Seq[(Array[Byte], String, ByteBuffer => Any)](
      (old, "no header", _.put(0, 0.toByte)),
      (old.take(100), "no header", identity),
      (dx10.take(140), "no header of DX10", identity),
      (old, "it is 16 × -1", _.putInt(12, -1)),
      (old, "it is 1000000 × 16", _.putInt(16, 1_000_000)),
      (old, "32 bits a texel in no blocks", _.putInt(80, 0x41).putInt(88, 32)),
      (old, "format 'DXT4'", _.put(87, '4'.toByte)),
      (dx10, "DXGI format 28", _.putInt(128, 28)),
      (old, "a cube, a volume or an array", _.putInt(112, 0x200)),
      (old, "a cube, a volume or an array", _.putInt(112, 0x200000)),
      (dx10, "a cube, a volume or an array", _.putInt(132, 4)),
      (dx10, "a cube, a volume or an array", _.putInt(136, 4)),
      (dx10, "a cube, a volume or an array", _.putInt(140, 6)),
      (old, "6 levels", _.putInt(28, 6)),
      (old, "level 0 ends at byte 1152 of 496", _.putInt(12, 64)))) {
      val spoilt = file.clone
      spoil(ByteBuffer.wrap(spoilt).order(LITTLE_ENDIAN))
      val message = intercept[IllegalArgumentException](read(spoilt)).getMessage
      assert(message.startsWith("image 'wall' is not a DDS file that is read here: ") && message.contains(problem))
    }
  }

  test("20 000 spoilt files give an image or a refusal, and none takes more memory than its file") {
    val random = Random(42)
    val image = TestImages.blocks(64, 64, TexelFormat.Bc1, srgb = false)
    val files = Seq(DdsBytes.of(image), DdsBytes.of(image, dxgi = 71))
    val outcomes = for (i <- 0 until 20_000) yield {
      val file = files(i % 2)
      val spoilt = if (random.nextInt(4) == 0) file.take(random.nextInt(file.length)) else file.clone
      for (_ <- 0 to random.nextInt(3) if spoilt.nonEmpty) {
        spoilt(random.nextInt(Math.min(spoilt.length, 148))) = Seq(random.nextInt(), 0, 255, 1)(random.nextInt(4)).toByte
      }
      try {
        assert(read(spoilt).levels.map(_.byteSize).sum <= spoilt.length)
        "read"
      } catch {
        case _: IllegalArgumentException => "refused"
      }
    }
    assert(outcomes.toSet == Set("read", "refused"))
  }
}
