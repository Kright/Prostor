package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.importer.cache.PackedVersions
import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.JAVA_FLOAT
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Gives each version of a mesh the tangents of MikkTSpace; a vertex whose triangles disagree about them becomes several. */
object TangentBuilder {
  def build(mesh: Mesh)(using Arena): Mesh =
    Using.resource(Arena.ofConfined()) { scratch =>
      val versions = PackedVersions(mesh)(using scratch)
      val corners = versions.indices
      val tangents = tangentsOf(mesh, versions)(using scratch)

      val table = WideIndices.allocate(corners.size)(using scratch)
      val vertexCount = MeshoptCalls.generateVertexRemap(table, indices = null,
        ArraySeq(VertexField.indices(corners), VertexField.tangents(tangents)))

      val gatherer = VertexGatherer(mesh, vertexCount)
      val indices = IndexStream.allocate(corners.size, vertexCount)
      for (corner <- FastRange(corners.size)) {
        val vertex = table(corner)
        gatherer.copy(from = corners(corner), to = vertex)
        gatherer.surface.setTangent(vertex, tangents.tangent(corner), tangents.bitangentSign(corner))
        indices(corner) = vertex
      }
      gatherer.toMesh(indices, versions.lods, hasTangents = true)
    }

  /** a vertex for each corner, with nothing but the tangent */
  private def tangentsOf(mesh: Mesh, versions: PackedVersions)(using arena: Arena): SurfaceStream = {
    val corners = versions.indices
    val generated = arena.allocate(16L * corners.size, 4)
    val normals = UnpackedNormals.of(mesh.surface)
    for (lod <- versions.lods) {
      MeshoptCalls.generateTangents(generated.asSlice(16L * lod.firstIndex, 16L * lod.indexCount),
        WideIndices.part(corners, lod.firstIndex, lod.indexCount), mesh.positions, normals, VertexField.uvs(mesh.surface))
    }

    val result = SurfaceStream.allocate(corners.size)
    for (corner <- FastRange(corners.size)) {
      val along = perpendicular(mesh.surface.normal(corners(corner)), component(generated, corner, 0), component(generated, corner, 1),
        component(generated, corner, 2))
      // the generator takes v as growing upwards, in our images it grows downwards
      result.setTangent(corner, along, bitangentSign = -component(generated, corner, 3))
    }
    result
  }

  private def component(tangents: MemorySegment, corner: Int, i: Int): Double =
    tangents.get(JAVA_FLOAT, 16L * corner + 4 * i)

  /** where uv has no direction the generator returns x, be the normal x or not */
  private def perpendicular(normal: Pga3dVector, x: Double, y: Double, z: Double): Pga3dVector = {
    val tangent = Pga3dVector(x, y, z)
    val inPlane = tangent - normal * normal.antiDotI(tangent)
    if (inPlane.normSquare > 1e-6) inPlane else Pga3dVector.crossRightHanded(normal, if (Math.abs(normal.z) < 0.5) Pga3dVector.z else Pga3dVector.y)
  }
}
