package me.kright.prostor.importer.files

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.Pixels
import me.kright.prostor.model.TexelFormat

import java.lang.foreign.ValueLayout.JAVA_LONG_UNALIGNED
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.ByteOrder.LITTLE_ENDIAN

/** Blocks into RGBA8, for a device that has none and for who looks at the texels here. */
object BlockUnpacker {
  private val long = JAVA_LONG_UNALIGNED.withOrder(LITTLE_ENDIAN).nn

  def canUnpack(format: TexelFormat): Boolean = format != TexelFormat.Bc7

  /** @param blocks of one level; of `Rgba8`, texels, which are copied */
  def unpack(blocks: MemorySegment, format: TexelFormat, width: Int, height: Int)(using Arena): Pixels = {
    require(canUnpack(format), s"blocks of $format are not unpacked here")
    val pixels = Pixels.allocate(width, height)
    if (format == TexelFormat.Rgba8) {
      pixels.memory.copyFrom(blocks)
      return pixels
    }
    val across = Math.ceilDiv(width, 4)
    val colors = new Array[Int](4)
    val first, second = new Array[Int](8)
    for (blockY <- FastRange(Math.ceilDiv(height, 4)); blockX <- FastRange(across)) {
      val at = (blockY * across + blockX).toLong * format.blockBytes
      val head = blocks.get(long, at)
      val tail = if (format.blockBytes == 16) blocks.get(long, at + 8) else head
      format match {
        case TexelFormat.Bc3 => stepsOf(head, first)
        case TexelFormat.Bc5 =>
          stepsOf(head, first)
          stepsOf(tail, second)
        case _ =>
      }
      if (format != TexelFormat.Bc5) colorsOf(tail, mayHaveHoles = format == TexelFormat.Bc1, colors)

      for (y <- FastRange(Math.min(4, height - 4 * blockY)); x <- FastRange(Math.min(4, width - 4 * blockX))) {
        val i = 4 * y + x
        pixels(4 * blockX + x, 4 * blockY + y) = format match {
          case TexelFormat.Bc5 => Pixels.pack(first(stepAt(head, i)), second(stepAt(tail, i)), 0, 255)
          case TexelFormat.Bc3 => colorAt(tail, i, colors) & 0xFFFFFF | first(stepAt(head, i)) << 24
          case TexelFormat.Bc2 => colorAt(tail, i, colors) & 0xFFFFFF | ((head >>> 4 * i).toInt & 0xF) * 17 << 24
          case _ => colorAt(tail, i, colors)
        }
      }
    }
    pixels
  }

  private def colorAt(block: Long, i: Int, colors: Array[Int]): Int = colors((block >>> 32 + 2 * i).toInt & 3)

  private def stepAt(block: Long, i: Int): Int = (block >>> 16 + 3 * i).toInt & 7

  /** two ends of 5, 6 and 5 bits and what lies between them
   *
   * @param mayHaveHoles BC1: where the ends stand the other way, the last one is no colour */
  private def colorsOf(block: Long, mayHaveHoles: Boolean, colors: Array[Int]): Unit = {
    val a = block.toInt & 0xFFFF
    val b = (block >>> 16).toInt & 0xFFFF
    colors(0) = opaque(red(a), green(a), blue(a))
    colors(1) = opaque(red(b), green(b), blue(b))
    if (mayHaveHoles && a <= b) {
      colors(2) = opaque((red(a) + red(b) + 1) / 2, (green(a) + green(b) + 1) / 2, (blue(a) + blue(b) + 1) / 2)
      colors(3) = 0
    } else {
      colors(2) = opaque(third(red(a), red(b)), third(green(a), green(b)), third(blue(a), blue(b)))
      colors(3) = opaque(third(red(b), red(a)), third(green(b), green(a)), third(blue(b), blue(a)))
    }
  }

  /** the numbers of a channel that has a block for itself */
  private def stepsOf(block: Long, steps: Array[Int]): Unit = {
    val a = block.toInt & 0xFF
    val b = (block >>> 8).toInt & 0xFF
    steps(0) = a
    steps(1) = b
    if (a > b) {
      for (i <- FastRange(1, 7)) steps(i + 1) = ((7 - i) * a + i * b + 3) / 7
    } else {
      for (i <- FastRange(1, 5)) steps(i + 1) = ((5 - i) * a + i * b + 2) / 5
      steps(6) = 0
      steps(7) = 255
    }
  }

  private inline def red(color: Int): Int = color >> 11 << 3 | color >> 13

  private inline def green(color: Int): Int = (color >> 5 & 0x3F) << 2 | color >> 9 & 0x3

  private inline def blue(color: Int): Int = (color & 0x1F) << 3 | color >> 2 & 0x7

  private inline def third(near: Int, far: Int): Int = (2 * near + far + 1) / 3

  private inline def opaque(r: Int, g: Int, b: Int): Int = Pixels.pack(r, g, b, 255)
}
