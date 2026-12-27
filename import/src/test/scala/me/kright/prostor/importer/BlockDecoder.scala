package me.kright.prostor.importer

import me.kright.prostor.model.TexelFormat

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}

object BlockDecoder {
  def decode(blocks: MemorySegment, format: TexelFormat, width: Int, height: Int)(using Arena): Pixels = {
    val pixels = Pixels.allocate(width, height)
    val perRow = Math.ceilDiv(width, 4)
    for (y <- 0 until height by 4; x <- 0 until width by 4) {
      val block = blocks.asSlice((y / 4 * perRow + x / 4) * 16L, 16).nn.toArray(JAVA_BYTE).nn
      val texels = if (format == TexelFormat.Bc7) Bc7Decoder.decode(block) else decodeBc5(block)
      for (i <- 0 until 16; toX = x + i % 4; toY = y + i / 4 if toX < width && toY < height) {
        pixels(toX, toY) = texels(i)
      }
    }
    pixels
  }

  private def decodeBc5(block: Array[Byte]): Array[Int] = {
    val red = decodeBc4(block.take(8))
    val green = decodeBc4(block.drop(8))
    Array.tabulate(16)(i => Pixels.pack(red(i), green(i), 0, 255))
  }

  private def decodeBc4(block: Array[Byte]): Array[Int] = {
    val bits = BlockBits(block)
    val a = bits.take(8)
    val b = bits.take(8)
    val values =
      if (a > b) {
        Array(a, b) ++ Array.tabulate(6)(i => ((6 - i) * a + (i + 1) * b) / 7)
      } else {
        Array(a, b) ++ Array.tabulate(4)(i => ((4 - i) * a + (i + 1) * b) / 5) ++ Array(0, 255)
      }
    Array.fill(16)(values(bits.take(3)))
  }
}
