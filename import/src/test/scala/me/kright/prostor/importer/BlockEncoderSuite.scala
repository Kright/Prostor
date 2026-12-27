package me.kright.prostor.importer

import me.kright.prostor.importer.files.{ImageDecoder, KtxTexture}
import me.kright.prostor.importer.leaves.CutOutCoverage
import me.kright.prostor.model.TexelFormat
import org.lwjgl.stb.STBDXT.nstb_compress_bc5_block
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}
import java.util.concurrent.{Callable, Executors}
import scala.jdk.CollectionConverters.*
import scala.util.Using

class BlockEncoderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  private val photograph = ImageDecoder.decode(TestImages.encoded("images/photograph.jpg"))

  private def normals(name: String): Pixels =
    MipChain.make(NormalMips(ImageDecoder.decode(TestImages.encoded(s"images/$name")), scale = 1))(0)

  for ((name, pixels, format, channelCount) <- Seq(
    ("a photograph", photograph, TexelFormat.Bc7, 4),
    ("a normal map", normals("normals.jpg"), TexelFormat.Bc5, 2))) {
    test(s"$name in $format is above 40 dB") {
      val decoded = BlockDecoder.decode(encode(pixels, format), format, pixels.width, pixels.height)
      val decibels = TestImages.decibels(decoded, pixels, channelCount)
      info(f"$decibels%.1f dB")
      assert(decibels > 40)
    }
  }

  test("Bc5 of a very rough normal map is within 2 dB of the best end points a search finds") {
    val rough = normals("normals-rough.jpg")
    val decoded = BlockDecoder.decode(encode(rough, TexelFormat.Bc5), TexelFormat.Bc5, rough.width, rough.height)
    val decibels = TestImages.decibels(decoded, rough, channelCount = 2)
    val best = Bc4Search.decibels(rough)
    info(f"$decibels%.1f dB, the search $best%.1f dB")
    assert(decibels > best - 2)
  }

  test("an opaque texel may lose the last step of its alpha, no more") {
    val decoded = BlockDecoder.decode(encode(photograph, TexelFormat.Bc7), TexelFormat.Bc7, photograph.width, photograph.height)
    assert(TestImages.texels(decoded).forall(Pixels.alpha(_) >= 254))
  }

  for (format <- Seq(TexelFormat.Bc7, TexelFormat.Bc5)) {
    test(s"$format: sides that are not multiples of four, down to one pixel") {
      val ramp = TestImages.make(5, 7) { (x, y) =>
        val value = 100 + 9 * x + 5 * y
        Pixels.pack(value, value, if (format == TexelFormat.Bc7) value else 0, 255)
      }
      for (level <- MipChain.make(DataMips(ramp))) {
        val blocks = encode(level, format)
        assert(blocks.byteSize == 16L * Math.ceilDiv(level.width, 4) * Math.ceilDiv(level.height, 4))
        val decoded = BlockDecoder.decode(blocks, format, level.width, level.height)
        for ((actual, expected) <- TestImages.texels(decoded).zip(TestImages.texels(level))) {
          assert(TestImages.channels(actual).zip(TestImages.channels(expected)).forall((a, e) => Math.abs(a - e) <= 4), s"${level.width} × ${level.height}")
        }
      }
    }

    test(s"$format: strips on 16 threads, last ones first, give the bytes of the whole image") {
      val tall = TestImages.make(300, 1100)((x, y) => photograph(x % 256, (y + x / 256 * 40) % 256))
      val whole = arrayOf(wholeImage(tall, format))
      val encoders = Seq.fill(6)(BlockEncoder(tall, format))
      assert(encoders.head.stripCount == 5)
      val jobs = for (strip <- 4 to 0 by -1; encoder <- encoders) yield (() => encoder.encodeStrip(strip)): Callable[Unit]
      Using.resource(Executors.newFixedThreadPool(16).nn) { threads =>
        threads.invokeAll(jobs.asJava).nn.forEach(_.get)
      }
      for (encoder <- encoders) {
        assert(arrayOf(encoder.blocks).sameElements(whole))
      }
    }
  }

  test("the coverage of a cut-out survives the encoding within 2 %") {
    val levels = MipChain.make(ColorMips(TestImages.leaves(512, 400, seed = 7), opaque = false))
    val coverage = CutOutCoverage(0.5)
    coverage.keep(levels)
    val shares = levels.filter(_.width >= 16).map { level =>
      coverage.share(BlockDecoder.decode(encode(level, TexelFormat.Bc7), TexelFormat.Bc7, level.width, level.height))
    }
    info(shares.map(share => f"$share%.3f").mkString(" "))
    assert(shares.forall(share => Math.abs(share - coverage.share(levels(0))) <= 0.02))
  }

  private def encode(pixels: Pixels, format: TexelFormat): MemorySegment = {
    val encoder = BlockEncoder(pixels, format)
    encoder.encodeAll()
    encoder.blocks
  }

  private def wholeImage(pixels: Pixels, format: TexelFormat): MemorySegment =
    if (format == TexelFormat.Bc7) {
      Using.resource(KtxTexture(pixels.width, pixels.height, TexelFormat.Rgba8, srgb = false, levelCount = 1)) { texture =>
        texture.level(0).copyFrom(pixels.memory)
        texture.compressToBc7()
        MemorySegment.ofArray(arrayOf(texture.level(0))).nn
      }
    } else {
      val blocks = summon[Arena].allocate(format.byteSize(pixels.width, pixels.height)).nn
      val texels = summon[Arena].allocate(32).nn
      for (y <- 0 until pixels.height by 4; x <- 0 until pixels.width by 4) {
        for (i <- 0 until 16) {
          val texel = pixels(Math.min(x + i % 4, pixels.width - 1), Math.min(y + i / 4, pixels.height - 1))
          texels.set(JAVA_BYTE, i * 2L, Pixels.red(texel).toByte)
          texels.set(JAVA_BYTE, i * 2L + 1, Pixels.green(texel).toByte)
        }
        nstb_compress_bc5_block(blocks.address + (y / 4 * Math.ceilDiv(pixels.width, 4) + x / 4) * 16L, texels.address)
      }
      blocks
    }

  private def arrayOf(memory: MemorySegment): Array[Byte] = memory.toArray(JAVA_BYTE).nn
}
