package me.kright.prostor.importer

import me.kright.prostor.importer.files.ImageDecoder
import me.kright.prostor.model.TexelFormat
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}

/** 256 random blocks, 32 of each mode of BC7. */
class BlockDecoderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  for ((format, byPillow) <- Seq(TexelFormat.Bc7 -> "bc7-by-pillow.png", TexelFormat.Bc5 -> "bc5-by-pillow.png")) {
    test(s"the decoder of $format in these tests agrees with that of Pillow") {
      val blocks = MemorySegment.ofArray(TestImages.bytes("blocks/random.blocks")).nn
      val decoded = BlockDecoder.decode(blocks, format, 64, 64)
      val expected = ImageDecoder.decode(TestImages.encoded(s"blocks/$byPillow"))
      for (y <- 0 until 64; x <- 0 until 64) {
        assert(TestImages.channels(decoded(x, y)) == TestImages.channels(expected(x, y)), s"at $x, $y, mode ${(y / 4 * 16 + x / 4) % 8}")
      }
    }
  }
}
