package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{Mesh, PositionStream}

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Where parts of one node touch: simplified apart, they must keep these places, or cracks open between them. */
object SeamFinder {
  /** @param meshes of the parts that are drawn together: one that repeats another, a collision mesh, would lock it whole */
  def sharedPlaces(meshes: ArraySeq[Mesh]): Set[Pga3dPoint] = {
    val parts = meshes.distinct
    if (parts.size < 2) return Set.empty

    Using.resource(Arena.ofConfined()) { scratch =>
      val starts = parts.scanLeft(0)((sum, mesh) => Math.addExact(sum, mesh.positions.size))
      val positions = PositionStream.allocate(starts.last)(using scratch)
      val owners = new Array[Int](positions.size)
      for (part <- parts.indices) {
        val memory = parts(part).positions.memory
        MemorySegment.copy(memory, 0, positions.memory, starts(part).toLong * PositionStream.stride, memory.byteSize)
        java.util.Arrays.fill(owners, starts(part), starts(part + 1), part)
      }

      val table = WideIndices.allocate(positions.size)(using scratch)
      MeshoptCalls.generatePositionRemap(table, positions)

      val result = Set.newBuilder[Pga3dPoint]
      for (vertex <- FastRange(positions.size)) {
        if (owners(vertex) != owners(table(vertex))) result += positions(vertex)
      }
      result.result()
    }
  }
}
