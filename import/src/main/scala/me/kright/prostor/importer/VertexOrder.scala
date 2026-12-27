package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.{IndexStream, Mesh, MeshletStream}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/**
 * Triangles of each version go in an order that shares vertices; vertices go by the coarsest version that uses them, so it reads a prefix. Those not
 * used are gone. A mesh that is cut has its triangles in the order of the pieces, and shares vertices within each.
 */
object VertexOrder {
  /** @param meshlets null for a mesh that is not cut */
  def order(mesh: Mesh, meshlets: MeshletLimits | Null = null)(using Arena): Mesh =
    Using.resource(Arena.ofConfined()) { scratch =>
      val coarsestFirst = WideIndices.allocate(mesh.lods.map(_.indexCount).sum)(using scratch)
      val startsThere = mesh.lods.scanRight(0)(_.indexCount + _).tail
      val cutter = if (meshlets == null) null else MeshletCutter(mesh.positions, meshlets)
      val pieces = ArraySeq.newBuilder[MeshletStream]
      for (i <- mesh.lods.indices) {
        val target = WideIndices.part(coarsestFirst, startsThere(i), mesh.lods(i).indexCount)
        MeshoptCalls.optimizeVertexCache(target, WideIndices.of(mesh, lod = i)(using scratch), mesh.positions.size)
        if (cutter != null) pieces += cutter.cut(target)(using scratch)
      }

      val table = WideIndices.allocate(mesh.positions.size)(using scratch)
      val vertexCount = MeshoptCalls.optimizeVertexFetchRemap(table, coarsestFirst)
      val gatherer = VertexGatherer(mesh, vertexCount)
      gatherer.copyAll(table)

      val indices = IndexStream.allocate(coarsestFirst.size, vertexCount)
      val starts = mesh.lods.scanLeft(0)(_ + _.indexCount)
      for (i <- mesh.lods.indices; k <- FastRange(mesh.lods(i).indexCount)) {
        indices(starts(i) + k) = table(coarsestFirst(startsThere(i) + k))
      }
      val lods = mesh.lods.zip(starts).map((lod, start) => lod.copy(firstIndex = start))
      gatherer.toMesh(indices, lods, meshlets = if (cutter == null) null else ShiftedMeshlets.joined(pieces.result(), lods))
    }
}
