package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.TexelFormat

import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import java.nio.ByteOrder

/** One level of an image while it is prepared: RGBA8, rows from the top. Rows go in and out as packed texels, red in the lowest byte. */
final class Pixels(val width: Int, val height: Int, val memory: MemorySegment) {
  require(memory.byteSize == TexelFormat.Rgba8.byteSize(width, height), s"${memory.byteSize} bytes are not $width × $height texels")

  def readRow(y: Int, row: Array[Int]): Unit =
    MemorySegment.copy(memory, Pixels.packed, rowOffset(y), row, 0, width)

  def writeRow(y: Int, row: Array[Int]): Unit =
    MemorySegment.copy(row, 0, memory, Pixels.packed, rowOffset(y), width)

  /** 4 numbers a texel, from 0 to 1 */
  def readRow(y: Int, row: Array[Float]): Unit = {
    val from = rowOffset(y)
    for (x <- FastRange(width)) {
      val texel = memory.get(Pixels.packed, from + x * 4L)
      row(4 * x) = Pixels.red(texel) / 255f
      row(4 * x + 1) = Pixels.green(texel) / 255f
      row(4 * x + 2) = Pixels.blue(texel) / 255f
      row(4 * x + 3) = Pixels.alpha(texel) / 255f
    }
  }

  def writeRow(y: Int, row: Array[Float]): Unit = {
    val to = rowOffset(y)
    for (x <- FastRange(width)) {
      val texel = Pixels.pack(
        r = Pixels.toByte(row(4 * x)),
        g = Pixels.toByte(row(4 * x + 1)),
        b = Pixels.toByte(row(4 * x + 2)),
        a = Pixels.toByte(row(4 * x + 3)))
      memory.set(Pixels.packed, to + x * 4L, texel)
    }
  }

  def apply(x: Int, y: Int): Int =
    memory.get(Pixels.packed, rowOffset(y) + x * 4L)

  def update(x: Int, y: Int, texel: Int): Unit =
    memory.set(Pixels.packed, rowOffset(y) + x * 4L, texel)

  def rows(from: Int, count: Int): MemorySegment =
    memory.asSlice(rowOffset(from), width * 4L * count)

  private def rowOffset(y: Int): Long = y * (width * 4L)
}

object Pixels {
  given CanEqual[Pixels | Null, Null] = CanEqual.derived

  private val packed: ValueLayout.OfInt = JAVA_INT.withOrder(ByteOrder.LITTLE_ENDIAN)

  def allocate(width: Int, height: Int)(using arena: Arena): Pixels =
    Pixels(width, height, arena.allocate(TexelFormat.Rgba8.byteSize(width, height), JAVA_INT.byteSize))

  inline def pack(r: Int, g: Int, b: Int, a: Int): Int = r | g << 8 | b << 16 | a << 24

  inline def red(texel: Int): Int = texel & 0xFF

  inline def green(texel: Int): Int = texel >>> 8 & 0xFF

  inline def blue(texel: Int): Int = texel >>> 16 & 0xFF

  inline def alpha(texel: Int): Int = texel >>> 24

  /** the nearest of 256 steps for a value from 0 to 1 */
  inline def toByte(value: Float): Int = (value * 255f + 0.5f).toInt
}
