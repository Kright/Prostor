package me.kright.prostor.model

import me.kright.gametools.pga3d.Pga3dVector

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.{JAVA_FLOAT, JAVA_INT}

/** 16 bytes a vertex: the normal and the tangent as [[OctahedralNormal]] packs them, uv as 2 × f32. */
final class SurfaceStream(val memory: MemorySegment) {
  val size: Int = StreamMemory.count(memory, SurfaceStream.stride)

  def normal(i: Int): Pga3dVector = OctahedralNormal.unpack(memory.get(JAVA_INT, offset(i)))

  def tangent(i: Int): Pga3dVector = OctahedralNormal.unpackTangent(memory.get(JAVA_INT, offset(i) + 4))

  /** 1 or -1: the bitangent is `sign × cross(normal, tangent)` */
  def bitangentSign(i: Int): Double = OctahedralNormal.unpackSign(memory.get(JAVA_INT, offset(i) + 4))

  def u(i: Int): Double = memory.get(JAVA_FLOAT, offset(i) + 8)

  def v(i: Int): Double = memory.get(JAVA_FLOAT, offset(i) + 12)

  def setNormal(i: Int, x: Double, y: Double, z: Double): Unit =
    memory.set(JAVA_INT, offset(i), OctahedralNormal.pack(x, y, z))

  def setTangent(i: Int, x: Double, y: Double, z: Double, bitangentSign: Double): Unit =
    memory.set(JAVA_INT, offset(i) + 4, OctahedralNormal.packTangent(x, y, z, bitangentSign))

  def setUv(i: Int, u: Double, v: Double): Unit = {
    memory.set(JAVA_FLOAT, offset(i) + 8, u.toFloat)
    memory.set(JAVA_FLOAT, offset(i) + 12, v.toFloat)
  }

  inline def setNormal(i: Int, normal: Pga3dVector): Unit =
    setNormal(i, normal.x, normal.y, normal.z)

  inline def setTangent(i: Int, tangent: Pga3dVector, bitangentSign: Double): Unit =
    setTangent(i, tangent.x, tangent.y, tangent.z, bitangentSign)

  private def offset(i: Int): Long = i.toLong * SurfaceStream.stride
}

object SurfaceStream {
  inline val stride = 16

  def allocate(count: Int)(using Arena): SurfaceStream =
    SurfaceStream(StreamMemory.allocate(count, stride))
}
