package me.kright.prostor.model

import me.kright.gametools.pga3d.Pga3dPoint

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.JAVA_FLOAT

/** 12 bytes a vertex: 3 × f32, metres. */
final class PositionStream(val memory: MemorySegment) {
  val size: Int = StreamMemory.count(memory, PositionStream.stride)

  def x(i: Int): Double = memory.get(JAVA_FLOAT, offset(i))

  def y(i: Int): Double = memory.get(JAVA_FLOAT, offset(i) + 4)

  def z(i: Int): Double = memory.get(JAVA_FLOAT, offset(i) + 8)

  def set(i: Int, x: Double, y: Double, z: Double): Unit = {
    memory.set(JAVA_FLOAT, offset(i), x.toFloat)
    memory.set(JAVA_FLOAT, offset(i) + 4, y.toFloat)
    memory.set(JAVA_FLOAT, offset(i) + 8, z.toFloat)
  }

  inline def apply(i: Int): Pga3dPoint = Pga3dPoint(x(i), y(i), z(i))

  inline def update(i: Int, point: Pga3dPoint): Unit = set(i, point.x, point.y, point.z)

  private def offset(i: Int): Long = i.toLong * PositionStream.stride
}

object PositionStream {
  inline val stride = 12

  def allocate(count: Int)(using Arena): PositionStream =
    PositionStream(StreamMemory.allocate(count, stride))
}
