package me.kright.prostor.sound.files

import me.kright.prostor.sound.SoundDecoder

import java.lang.foreign.{MemorySegment, ValueLayout}
import java.nio.ByteOrder

/** RIFF WAVE of whole numbers, 8 to 32 bits, or of floats, 32 and 64. */
private[files] final class WavFile(bytes: Array[Byte], name: String) extends SoundDecoder {
  private val all = MemorySegment.ofArray(bytes)
  private val format = chunk("fmt ")
  private val data = chunk("data")

  if (format.byteSize < 16) throw new IllegalArgumentException(s"$name: a format of ${format.byteSize} bytes in place of 16")
  private val kind = {
    val told = short(format, 0)
    // the extensible one has the true kind farther on
    if (told == WavFile.extensible && format.byteSize >= 26) short(format, 24) else told
  }
  val channels: Int = short(format, 2)
  val rate: Int = format.get(WavFile.int, 4)
  private val bits = short(format, 14)
  private val isWhole = kind == WavFile.whole && (bits == 8 || bits == 16 || bits == 24 || bits == 32)
  if (!isWhole && !(kind == WavFile.floating && (bits == 32 || bits == 64)))
    throw new IllegalArgumentException(s"$name: samples of $bits bits of the kind $kind; there may be whole numbers of 8, 16, 24, 32 bits and floats of 32 and 64")

  private val step = bits / 8
  private val count = data.byteSize / (step * channels)
  private var next = 0L

  def read(samples: Array[Float]): Int = {
    val frames = Math.min(samples.length / channels, count - next).toInt
    val first = next * channels
    var i = 0
    while (i < frames * channels) {
      samples(i) = sample((first + i) * step)
      i += 1
    }
    next += frames
    frames
  }

  def rewind(): Unit = next = 0

  private def sample(at: Long): Float = bits match {
    case 8 => ((data.get(ValueLayout.JAVA_BYTE, at) & 0xff) - 128) / 128f
    case 16 => data.get(WavFile.short, at) / 32768f
    case 24 => ((short(data, at) << 8 | data.get(ValueLayout.JAVA_BYTE, at + 2) << 24) >> 8) / 8388608f
    case 32 if isWhole => data.get(WavFile.int, at) / 2147483648f
    case 32 => data.get(WavFile.float, at)
    case _ => data.get(WavFile.double, at).toFloat
  }

  private def short(from: MemorySegment, at: Long): Int = from.get(WavFile.short, at) & 0xffff

  /** one that says it is longer than the file, as a recording that was broken off does, goes to its end */
  private def chunk(tag: String): MemorySegment = {
    var at = 12L
    while (at + 8 <= all.byteSize) {
      val size = all.get(WavFile.int, at + 4) & 0xffffffffL
      if (new String(bytes, at.toInt, 4, "ISO-8859-1") == tag) return all.asSlice(at + 8, Math.min(size, all.byteSize - at - 8))
      at += 8 + size + (size & 1)
    }
    throw new IllegalArgumentException(s"$name: a WAV without its part \"$tag\"")
  }
}


private[files] object WavFile {
  val short: ValueLayout.OfShort = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
  val int: ValueLayout.OfInt = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
  val float: ValueLayout.OfFloat = ValueLayout.JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
  val double: ValueLayout.OfDouble = ValueLayout.JAVA_DOUBLE_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
  inline val whole = 1
  inline val floating = 3
  inline val extensible = 0xfffe
}
