package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{IndexStream, Mesh}
import org.lwjgl.util.meshoptimizer.MeshOptimizer.*

import java.lang.foreign.ValueLayout.{JAVA_BYTE, JAVA_FLOAT}
import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/**
 * Takes triangles away from a mesh; its vertices stay as they are. Where uv, colour or bones break, or the tangents are mirrored, the break stays in its
 * place; a mere crease may be simplified across, or a flat-shaded mesh, all of creases, would get no versions.
 *
 * @param metresPerUv how far the texture moves for 1 of uv; 0 if uv does not matter
 * @param fixed       places whose vertices are never taken away
 * @param poses       the same vertices elsewhere, of a mesh with bones: moved alike with those around, or what is between them is missed
 */
final class MeshSimplifier(val mesh: Mesh, val metresPerUv: Double, val fixed: Set[Pga3dPoint], poses: ArraySeq[Mesh] = ArraySeq.empty)(using arena: Arena) {
  private val weights: ArraySeq[Double] = findWeights()
  private val attributes: VertexField = findAttributes()
  private val flags: MemorySegment = findFlags()

  /** Half of the triangles if it can, more if it cannot, none if all of them fell together. */
  def halved(indices: IndexStream): IndexStream = {
    val result = WideIndices.allocate(indices.size)
    val count = MeshoptCalls.simplify(result, indices, mesh.positions, attributes, weights, flags,
      targetIndexCount = indices.size / 6 * 3, options = meshopt_SimplifyPermissive | meshopt_SimplifySparse)
    WideIndices.part(result, first = 0, count)
  }

  /** the simplifier measures moves by the longest side of the box */
  private def findWeights(): ArraySeq[Double] = {
    val size = mesh.box.size
    val longest = Math.max(size.x, Math.max(size.y, size.z))
    val ofUv = if (longest > 0.0) MeshSimplifier.uvWeight * metresPerUv / longest else 0.0
    ArraySeq(MeshSimplifier.normalWeight, MeshSimplifier.normalWeight, MeshSimplifier.normalWeight, ofUv, ofUv) ++ ArraySeq.fill(3 * poses.size)(if (longest > 0.0) 1 / longest else 0.0)
  }

  /** the normal, uv, and the way to its place in each pose; zeros in place of a uv that does not matter, for it may be no number */
  private def findAttributes(): VertexField = {
    val stride = 4 * weights.size
    val memory = arena.allocate(mesh.positions.size.toLong * stride, 4)
    for (vertex <- FastRange(mesh.positions.size)) {
      val normal = mesh.surface.normal(vertex)
      val offset = vertex.toLong * stride
      memory.set(JAVA_FLOAT, offset, normal.x.toFloat)
      memory.set(JAVA_FLOAT, offset + 4, normal.y.toFloat)
      memory.set(JAVA_FLOAT, offset + 8, normal.z.toFloat)
      if (metresPerUv > 0.0) {
        memory.set(JAVA_FLOAT, offset + 12, mesh.surface.u(vertex).toFloat)
        memory.set(JAVA_FLOAT, offset + 16, mesh.surface.v(vertex).toFloat)
      }
      for (i <- poses.indices) {
        val way = poses(i).positions(vertex) - mesh.positions(vertex)
        memory.set(JAVA_FLOAT, offset + 20 + 12 * i, way.x.toFloat)
        memory.set(JAVA_FLOAT, offset + 24 + 12 * i, way.y.toFloat)
        memory.set(JAVA_FLOAT, offset + 28 + 12 * i, way.z.toFloat)
      }
    }
    VertexField(memory, stride, stride)
  }

  private def findFlags(): MemorySegment = {
    val result = arena.allocate(mesh.positions.size)
    val firstInPlace = WideIndices.allocate(mesh.positions.size)
    MeshoptCalls.generatePositionRemap(firstInPlace, mesh.positions)

    for (vertex <- FastRange(mesh.positions.size)) {
      val protect = if (isSurfaceBroken(vertex, firstInPlace(vertex))) meshopt_SimplifyVertex_Protect else 0
      val lock = if (fixed.contains(mesh.positions(vertex))) meshopt_SimplifyVertex_Lock else 0
      result.set(JAVA_BYTE, vertex, (protect | lock).toByte)
    }
    result
  }

  private def isSurfaceBroken(a: Int, b: Int): Boolean = {
    val surface = mesh.surface
    val colors = mesh.colors
    val bones = mesh.bones
    surface.u(a) != surface.u(b) || surface.v(a) != surface.v(b) ||
      (mesh.hasTangents && surface.bitangentSign(a) != surface.bitangentSign(b)) ||
      (colors != null && (colors.color(a) != colors.color(b) || colors.alpha(a) != colors.alpha(b))) ||
      (bones != null && !bones.areEqual(a, b))
  }
}

object MeshSimplifier {
  /** how much a normal turned by a radian counts beside a move of the surface by its whole size */
  inline val normalWeight = 0.25

  /** how much a move of the texture counts beside one of the surface by as many metres */
  inline val uvWeight = 0.5
}
