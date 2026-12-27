package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.SurfaceStream

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_FLOAT

object UnpackedNormals {
  private inline val stride = 12

  /** three floats a vertex */
  def of(surface: SurfaceStream)(using arena: Arena): VertexField = {
    val memory = arena.allocate(surface.size.toLong * stride, 4)
    for (i <- FastRange(surface.size)) {
      val normal = surface.normal(i)
      memory.set(JAVA_FLOAT, i.toLong * stride, normal.x.toFloat)
      memory.set(JAVA_FLOAT, i.toLong * stride + 4, normal.y.toFloat)
      memory.set(JAVA_FLOAT, i.toLong * stride + 8, normal.z.toFloat)
    }
    VertexField(memory, stride, stride)
  }
}
