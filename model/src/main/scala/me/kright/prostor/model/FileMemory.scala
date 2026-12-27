package me.kright.prostor.model

import java.io.{EOFException, IOException}
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.channels.FileChannel
import java.nio.file.Path
import scala.util.Using

/** A file beside the heap. Read and not mapped: a mapped file that is cut short later kills the process in a native call. */
object FileMemory {
  private inline val longestPiece = 1L << 30

  /** @param most bytes from the beginning */
  @throws[IOException]
  def read(file: Path, most: Long = Long.MaxValue)(using arena: Arena): MemorySegment = Using.resource(FileChannel.open(file)) { channel =>
    val memory = arena.allocate(Math.min(channel.size, most), 16)
    var offset = 0L
    while (offset < memory.byteSize) {
      val piece = memory.asSlice(offset, Math.min(memory.byteSize - offset, longestPiece))
      val count = channel.read(piece.asByteBuffer)
      if (count < 0) throw new EOFException(s"'$file' became shorter while it was read")
      offset += count
    }
    memory
  }
}
