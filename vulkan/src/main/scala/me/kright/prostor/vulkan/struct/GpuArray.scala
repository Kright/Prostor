package me.kright.prostor.vulkan.struct

import java.lang.foreign.{Arena, MemorySegment}

/** Structures one after another in native memory, as `FlatArray` holds them in an array of doubles. The memory belongs to the caller. */
final class GpuArray[T](memory: MemorySegment, val size: Int)(using struct: GpuStruct[T]) {
  /** as long as the elements, so an index past them throws */
  val segment: MemorySegment = memory.asSlice(0, size.toLong * struct.kind.size)

  inline def apply(i: Int): T = {
    GpuStruct.read[T](segment, i.toLong * GpuStruct.sizeOf[T])
  }

  inline def update(i: Int, inline value: T): Unit = {
    GpuStruct.write[T](value, segment, i.toLong * GpuStruct.sizeOf[T])
  }

  /** as `java.util.Arrays.setAll` */
  inline def setAll(inline element: Int => T): Unit = {
    GpuStruct.writeAll[T](size, segment, offset = 0)(element)
  }
}


object GpuArray {
  /** as many as fit */
  def apply[T](segment: MemorySegment)(using struct: GpuStruct[T]): GpuArray[T] = {
    new GpuArray[T](segment, Math.toIntExact(segment.byteSize / struct.kind.size))
  }

  def allocate[T](size: Int)(using arena: Arena, struct: GpuStruct[T]): GpuArray[T] = {
    new GpuArray[T](arena.allocate(size.toLong * struct.kind.size, struct.kind.align), size)
  }
}
