package me.kright.prostor.importer.cache

import java.io.InputStream
import java.lang.foreign.MemorySegment

/** a segment for `ImageIO`, without a copy on the heap */
private[importer] final class MemoryInputStream(memory: MemorySegment) extends InputStream {
  private val rest = memory.asByteBuffer.nn

  override def read(): Int = if (rest.hasRemaining) rest.get & 0xFF else -1

  override def read(to: Array[Byte], offset: Int, length: Int): Int =
    if (length == 0) 0
    else if (!rest.hasRemaining) -1
    else {
      val count = Math.min(length, rest.remaining)
      rest.get(to, offset, count)
      count
    }
}
