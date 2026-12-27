package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.cache.PackedVersions
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/**
 * A mesh where equal vertices are one, those that no version uses are gone, and so are triangles with two corners in one vertex. If a version has
 * no others, one of them stays: it is never empty.
 */
object VertexMerger {
  def merge(mesh: Mesh)(using Arena): Mesh =
    Using.resource(Arena.ofConfined()) { scratch =>
      val versions = PackedVersions(mesh)(using scratch)
      val indices = versions.indices
      val table = WideIndices.allocate(mesh.positions.size)(using scratch)
      val vertexCount = MeshoptCalls.generateVertexRemap(table, indices, fields(mesh))

      val gatherer = VertexGatherer(mesh, vertexCount)
      gatherer.copyAll(table)

      var kept = 0
      val lods = versions.lods.map { lod =>
        val first = kept
        for (i <- lod.firstIndex until lod.firstIndex + lod.indexCount by 3) {
          val a = table(indices(i))
          val b = table(indices(i + 1))
          val c = table(indices(i + 2))
          if (a != b && b != c && c != a) {
            indices(kept) = a
            indices(kept + 1) = b
            indices(kept + 2) = c
            kept += 3
          }
        }
        if (kept == first) {
          for (corner <- FastRange(3)) {
            indices(first + corner) = table(indices(lod.firstIndex + corner))
          }
          kept += 3
        }
        MeshLod(first, kept - first, lod.error)
      }

      val result = IndexStream.allocate(kept, vertexCount)
      for (i <- FastRange(kept)) {
        result(i) = indices(i)
      }
      gatherer.toMesh(result, lods)
    }

  /** bytes of tangents that the mesh says it does not have do not count */
  private def fields(mesh: Mesh): ArraySeq[VertexField] = {
    val result = ArraySeq.newBuilder[VertexField]
    result += VertexField.positions(mesh.positions)
    result += VertexField.normals(mesh.surface)
    result += VertexField.uvs(mesh.surface)
    if (mesh.hasTangents) result += VertexField.tangents(mesh.surface)
    if (mesh.colors != null) result += VertexField.colors(mesh.colors)
    if (mesh.bones != null) result += VertexField.bones(mesh.bones)
    result.result()
  }
}
