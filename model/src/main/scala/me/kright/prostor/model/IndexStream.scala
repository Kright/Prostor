package me.kright.prostor.model

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.{JAVA_CHAR, JAVA_INT}

/** Indices of vertices, three a triangle: 32-bit when `wide`, else 16-bit. */
final class IndexStream(val memory: MemorySegment, val wide: Boolean) {
  val size: Int = StreamMemory.count(memory, IndexStream.stride(wide))

  def apply(i: Int): Int =
    if (wide) memory.get(JAVA_INT, i * 4L) else memory.get(JAVA_CHAR, i * 2L)

  def update(i: Int, vertex: Int): Unit = {
    if (wide) {
      memory.set(JAVA_INT, i * 4L, vertex)
    } else {
      require((vertex & 0xFFFF) == vertex, s"index $i is $vertex, it does not fit into 16 bits")
      memory.set(JAVA_CHAR, i * 2L, vertex.toChar)
    }
  }
}

object IndexStream {
  def stride(wide: Boolean): Int = if (wide) 4 else 2

  def allocate(indexCount: Int, vertexCount: Int)(using Arena): IndexStream = {
    val wide = vertexCount > 65536
    IndexStream(StreamMemory.allocate(indexCount, stride(wide)), wide)
  }
}
