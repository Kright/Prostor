package me.kright.prostor.importer

import java.lang.foreign.MemorySegment
import java.nio.ByteBuffer

/** Memory for what takes a `ByteBuffer`, which has less than 2 GB. */
private object ByteBuffers {
  private inline val longest = 1L << 30

  /** one after another */
  def of(memory: MemorySegment): Iterator[ByteBuffer] =
    Iterator.iterate(0L)(_ + longest).takeWhile(_ < memory.byteSize)
      .map(offset => memory.asSlice(offset, Math.min(memory.byteSize - offset, longest)).asByteBuffer)
}
