package me.kright.prostor.vulkan.struct

import java.lang.foreign.MemorySegment

/** The shape of the methods of the wrapper that take a value of any `GpuStruct`: a push, transient memory, an upload. */
final class BumpWriter(val segment: MemorySegment) {
  var end: Long = 0

  inline def write[T](inline value: T): Long = {
    val at = reserve(GpuStruct.sizeOf[T])
    GpuStruct.write(value, segment, at)
    at
  }

  inline def writeAll[T](count: Int)(inline element: Int => T): Long = {
    val at = reserve(count * GpuStruct.sizeOf[T])
    GpuStruct.writeAll[T](count, segment, at)(element)
    at
  }

  def reserve(bytes: Int): Long = {
    val at = end
    end = (at + bytes + 15) / 16 * 16
    at
  }
}
