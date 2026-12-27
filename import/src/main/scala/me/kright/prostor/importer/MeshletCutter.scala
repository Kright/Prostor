package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{IndexStream, MeshletStream, PositionStream, StreamMemory}

import java.lang.foreign.ValueLayout.{JAVA_BYTE, JAVA_FLOAT, JAVA_INT}
import java.lang.foreign.{Arena, MemorySegment}
import scala.util.Using

/** Cuts versions of a mesh into pieces of triangles that lie together and look one way. */
final class MeshletCutter(positions: PositionStream, limits: MeshletLimits) {
  /** Puts the triangles in the order of the pieces.
   *
   * @param indices of one version, 32 bits each, in an order that shares vertices
   * @return the pieces, with ranges of these indices */
  def cut(indices: IndexStream)(using Arena): MeshletStream =
    Using.resource(Arena.ofConfined()) { scratch =>
      val pieces = StreamMemory.allocate(MeshoptCalls.meshletsBound(indices.size, limits), MeshoptCalls.meshletBytes)(using scratch)
      val vertices = WideIndices.allocate(indices.size)(using scratch)
      val corners = scratch.allocate(indices.size)
      val count = MeshoptCalls.buildMeshlets(pieces, vertices, corners, indices, positions, limits)

      val result = MeshletStream.allocate(count)
      val bounds = scratch.allocate(MeshoptCalls.boundsBytes, 4)
      val (unordered, ordered) = (WideIndices.allocate(3 * limits.triangles)(using scratch), WideIndices.allocate(3 * limits.triangles)(using scratch))
      var first = 0
      for (i <- FastRange(count)) {
        val piece = pieces.asSlice(MeshoptCalls.meshletBytes * i.toLong, MeshoptCalls.meshletBytes)
        val ofVertices = WideIndices.part(vertices, piece.get(JAVA_INT, 0), piece.get(JAVA_INT, 8))
        val range = WideIndices.part(indices, first, 3 * piece.get(JAVA_INT, 12))
        val firstCorner = piece.get(JAVA_INT, 4)
        for (k <- FastRange(range.size)) unordered(k) = java.lang.Byte.toUnsignedInt(corners.get(JAVA_BYTE, firstCorner + k))
        MeshoptCalls.optimizeVertexCache(ordered, WideIndices.part(unordered, 0, range.size), ofVertices.size)
        for (k <- FastRange(range.size)) range(k) = ofVertices(ordered(k))

        MeshoptCalls.computeClusterBounds(bounds, range, positions)
        result.setRange(i, first, range.size)
        setBounds(result, i, bounds, ofVertices)
        first += range.size
      }
      result.measureNarrowest(positions, indices)
      result
    }

  private def setBounds(result: MeshletStream, i: Int, bounds: MemorySegment, vertices: IndexStream): Unit = {
    val center = Pga3dPoint(bounds.get(JAVA_FLOAT, 0), bounds.get(JAVA_FLOAT, 4), bounds.get(JAVA_FLOAT, 8))
    val radius = bounds.get(JAVA_FLOAT, 12)
    if (radius > 0 && radius < Float.PositiveInfinity) {
      result.setBall(i, center, farthest(center, vertices))
      result.setCone(i, bounds.get(JAVA_BYTE, 44), bounds.get(JAVA_BYTE, 45), bounds.get(JAVA_BYTE, 46), bounds.get(JAVA_BYTE, 47))
    } else {
      // triangles without area, or of a size whose squares are no floats: the tool gives no bounds
      val first = positions(vertices(0))
      result.setBall(i, first, farthest(first, vertices))
      result.setCone(i, 0, 0, 0, cutoff = MeshletCutter.neverTurnedAway)
    }
  }

  /** the least float that is no less than each distance: that of the tool may be less in its last digits */
  private def farthest(center: Pga3dPoint, vertices: IndexStream): Double = {
    var square = 0.0
    for (k <- FastRange(vertices.size)) square = Math.max(square, (positions(vertices(k)) - center).normSquare)
    val distance = Math.nextUp(Math.sqrt(square))
    val rounded = distance.toFloat
    if (rounded >= distance) rounded else Math.nextUp(rounded)
  }
}

object MeshletCutter {
  /** To be raised when the same mesh and limits give other pieces: prepared models that are cut are then made anew, and only they. */
  val version = 2

  private val neverTurnedAway: Byte = 127
}
