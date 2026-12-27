package me.kright.prostor.model

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.JAVA_BYTE

/** 4 bytes a vertex: RGBA8, linear; multiplies the base colour and the opacity. What is outside of 0..1 is clamped. */
final class ColorStream(val memory: MemorySegment) {
  val size: Int = StreamMemory.count(memory, ColorStream.stride)

  def color(i: Int): LinearColor = LinearColor(channel(i, 0), channel(i, 1), channel(i, 2))

  def alpha(i: Int): Double = channel(i, 3)

  def set(i: Int, color: LinearColor, alpha: Double): Unit = {
    setChannel(i, 0, color.r)
    setChannel(i, 1, color.g)
    setChannel(i, 2, color.b)
    setChannel(i, 3, alpha)
  }

  private def channel(i: Int, c: Int): Double =
    java.lang.Byte.toUnsignedInt(memory.get(JAVA_BYTE, i.toLong * ColorStream.stride + c)) / 255.0

  private def setChannel(i: Int, c: Int, value: Double): Unit =
    memory.set(JAVA_BYTE, i.toLong * ColorStream.stride + c, Math.round(Math.clamp(value, 0.0, 1.0) * 255.0).toByte)
}

object ColorStream {
  given CanEqual[ColorStream | Null, Null] = CanEqual.derived

  inline val stride = 4

  def allocate(count: Int)(using Arena): ColorStream =
    ColorStream(StreamMemory.allocate(count, stride))
}
