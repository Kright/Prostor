package me.kright.prostor.model

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.{JAVA_BYTE, JAVA_FLOAT, JAVA_INT}

/** 32 bytes a piece: the centre and the radius of a ball around it, 4 × f32; a cone around its normals, the axis and the cutoff, 4 × snorm8; the range of the indices
 * of the mesh, 2 × i32; how narrow its triangles are, f32. */
final class MeshletStream(val memory: MemorySegment) {
  val size: Int = StreamMemory.count(memory, MeshletStream.stride)

  def center(i: Int): Pga3dPoint = Pga3dPoint(float(i, 0), float(i, 4), float(i, 8))

  def radius(i: Int): Double = float(i, 12)

  /** of about unit length */
  def axis(i: Int): Pga3dVector = Pga3dVector(steps(i, 16) / 127.0, steps(i, 17) / 127.0, steps(i, 18) / 127.0)

  /** The piece is turned away whole from an eye where `dot(center - eye, axis) >= cutoff * |center - eye| + radius`; 1 for one that never is. */
  def cutoff(i: Int): Double = steps(i, 19) / 127.0

  /** among those of the mesh */
  def firstIndex(i: Int): Int = memory.get(JAVA_INT, offset(i) + 20)

  def indexCount(i: Int): Int = memory.get(JAVA_INT, offset(i) + 24)

  /** Metres: no triangle has a lesser height; 0 if nobody has measured it, and then the cone is of no use: a triangle that a grid of pixels makes flat may
   * turn over, so one that is seen from behind may be drawn. */
  def narrowest(i: Int): Double = float(i, 28)

  def setBall(i: Int, center: Pga3dPoint, radius: Double): Unit = {
    memory.set(JAVA_FLOAT, offset(i), center.x.toFloat)
    memory.set(JAVA_FLOAT, offset(i) + 4, center.y.toFloat)
    memory.set(JAVA_FLOAT, offset(i) + 8, center.z.toFloat)
    memory.set(JAVA_FLOAT, offset(i) + 12, radius.toFloat)
  }

  /** in steps of 1/127, for who has rounded them must have made the cone wider by it */
  def setCone(i: Int, axisX: Byte, axisY: Byte, axisZ: Byte, cutoff: Byte): Unit = {
    memory.set(JAVA_BYTE, offset(i) + 16, axisX)
    memory.set(JAVA_BYTE, offset(i) + 17, axisY)
    memory.set(JAVA_BYTE, offset(i) + 18, axisZ)
    memory.set(JAVA_BYTE, offset(i) + 19, cutoff)
  }

  def setRange(i: Int, firstIndex: Int, indexCount: Int): Unit = {
    memory.set(JAVA_INT, offset(i) + 20, firstIndex)
    memory.set(JAVA_INT, offset(i) + 24, indexCount)
  }

  /** Finds [[narrowest]] of all pieces.
   *
   * @param indices of the ranges */
  def measureNarrowest(positions: PositionStream, indices: IndexStream): Unit = for (i <- FastRange(size)) {
    var least = Float.MaxValue.toDouble
    FastRange.cfor(firstIndex(i), _ < firstIndex(i) + indexCount(i), _ + 3) { k =>
      least = Math.min(least, MeshletStream.leastHeight(positions(indices(k)), positions(indices(k + 1)), positions(indices(k + 2))))
    }
    // no more than it is
    memory.set(JAVA_FLOAT, offset(i) + 28, (least * (1 - 1e-6)).toFloat)
  }

  private def float(i: Int, byte: Int): Double = memory.get(JAVA_FLOAT, offset(i) + byte)

  private def steps(i: Int, byte: Int): Int = memory.get(JAVA_BYTE, offset(i) + byte)

  private def offset(i: Int): Long = i.toLong * MeshletStream.stride
}

object MeshletStream {
  inline val stride = 32

  /** over the longest side; a triangle with two corners at one place is never drawn, and has any */
  private def leastHeight(a: Pga3dPoint, b: Pga3dPoint, c: Pga3dPoint): Double = {
    val (ab, bc, ca) = (b - a, c - b, a - c)
    val (shortest, longest) = (Math.min(ab.normSquare, Math.min(bc.normSquare, ca.normSquare)), Math.max(ab.normSquare, Math.max(bc.normSquare, ca.normSquare)))
    if (shortest == 0) Double.PositiveInfinity else Pga3dVector.crossRightHanded(ab, bc).norm / Math.sqrt(longest)
  }

  def allocate(count: Int)(using Arena): MeshletStream = MeshletStream(StreamMemory.allocate(count, stride))
}
