package me.kright.prostor.model

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}

/** What every stream does with its memory: elements of `stride` bytes, one after another, aligned to 4. */
object StreamMemory {
  private val anotherThread = Thread()

  def allocate(count: Int, stride: Int)(using arena: Arena): MemorySegment =
    arena.allocate(count.toLong * stride, ValueLayout.JAVA_INT.byteSize)

  def copy(memory: MemorySegment)(using arena: Arena): MemorySegment =
    arena.allocate(memory.byteSize, ValueLayout.JAVA_INT.byteSize).copyFrom(memory)

  /** `memory` itself if it is of this arena, else a copy */
  def within(memory: MemorySegment)(using arena: Arena): MemorySegment = if (memory.scope.equals(arena.scope)) memory else copy(memory)

  def count(memory: MemorySegment, stride: Int): Int = {
    require(memory.byteSize % stride == 0, s"${memory.byteSize} bytes do not hold a whole number of elements of $stride bytes")
    Math.toIntExact(memory.byteSize / stride)
  }

  def startsWith(memory: MemorySegment, start: Array[Byte]): Boolean =
    memory.byteSize >= start.length && memory.asSlice(0, start.length).mismatch(MemorySegment.ofArray(start)) == -1

  /** Other threads read a model, native tools take its addresses. */
  def requireShareable(memory: MemorySegment, owner: String): Unit = {
    require(memory.isNative, s"$owner: its memory is on the heap, allocate it in an Arena")
    requireAnyThread(memory, owner)
  }

  def requireAnyThread(memory: MemorySegment, owner: String): Unit = {
    require(memory.isAccessibleBy(anotherThread),
      s"$owner: its memory is of Arena.ofConfined and other threads cannot read it, take Arena.ofShared or Arena.ofAuto")
  }
}
