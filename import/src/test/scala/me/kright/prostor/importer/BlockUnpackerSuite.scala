package me.kright.prostor.importer

import me.kright.prostor.importer.files.{BlockUnpacker, ImageDecoder}
import me.kright.prostor.model.TexelFormat
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}

class BlockUnpackerSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  for (format <- Seq(TexelFormat.Bc1, TexelFormat.Bc2, TexelFormat.Bc3, TexelFormat.Bc5)) {
    test(s"256 random blocks of $format are unpacked as Pillow does it, to one step of 255: it cuts and this rounds") {
      val blocks = MemorySegment.ofArray(TestImages.bytes("blocks/random.blocks"))
      val unpacked = BlockUnpacker.unpack(blocks, format, 64, 64)
      val expected = ImageDecoder.decode(TestImages.encoded(s"blocks/${format.toString.toLowerCase}-by-pillow.png"))
      for (y <- 0 until 64; x <- 0 until 64) {
        val channels = TestImages.channels(unpacked(x, y)).zip(TestImages.channels(expected(x, y)))
        assert(channels.forall((ours, theirs) => Math.abs(ours - theirs) <= 1), s"at $x, $y")
      }
    }
  }

  test("a level smaller than its blocks takes their first texels") {
    val blocks = MemorySegment.ofArray(TestImages.bytes("blocks/random.blocks"))
    val whole = BlockUnpacker.unpack(blocks.asSlice(0, 4 * 16), TexelFormat.Bc3, 8, 8)
    val part = BlockUnpacker.unpack(blocks.asSlice(0, 4 * 16), TexelFormat.Bc3, 5, 7)
    for (y <- 0 until 7; x <- 0 until 5) assert(part(x, y) == whole(x, y))
  }

  test("BC7 is refused by name") {
    val refused = intercept[IllegalArgumentException](BlockUnpacker.unpack(MemorySegment.ofArray(new Array[Byte](16)), TexelFormat.Bc7, 4, 4))
    assert(refused.getMessage.contains("Bc7"))
  }
}
