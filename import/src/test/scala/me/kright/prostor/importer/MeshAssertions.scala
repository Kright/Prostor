package me.kright.prostor.importer

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Mesh, Uv}
import org.scalatest.Assertions

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE

object MeshAssertions extends Assertions {
  def bytes(memory: MemorySegment): Vector[Byte] =
    memory.toArray(JAVA_BYTE).toVector

  def areaOf(mesh: Mesh, lod: Int): Double =
    mesh.triangles(lod).toArray.map(_.area).sum

  /** Each triangle of a version, by its vertices and its front, and how often it is there. */
  def cornersOf(mesh: Mesh, lod: Int): Map[Vector[(Pga3dPoint, Pga3dVector, Uv)], Int] = {
    val range = mesh.lods(lod)
    val triangles = Vector.tabulate(range.indexCount / 3) { t =>
      val corners = Vector.tabulate(3) { corner =>
        val vertex = mesh.indices(range.firstIndex + 3 * t + corner)
        (mesh.positions(vertex), mesh.surface.normal(vertex), Uv(mesh.surface.u(vertex), mesh.surface.v(vertex)))
      }
      Vector.tabulate(3)(turn => corners.drop(turn) ++ corners.take(turn)).minBy(_.toString)
    }
    triangles.groupMapReduce(identity)(_ => 1)(_ + _)
  }

  /** every number is one, and a shader can build its frame out of the normal and the tangent */
  def assertSound(mesh: Mesh): Unit = {
    for (vertex <- 0 until mesh.positions.size) {
      val normal = mesh.surface.normal(vertex)
      assert(Math.abs(normal.norm - 1.0) < 1e-9, s"$mesh, vertex $vertex: normal $normal")
      if (mesh.hasTangents) {
        val bitangent = Pga3dVector.crossRightHanded(normal, mesh.surface.tangent(vertex))
        assert(Math.abs(bitangent.norm - 1.0) < 1e-3, s"$mesh, vertex $vertex: tangent ${mesh.surface.tangent(vertex)} for normal $normal")
      }
    }
    for (lod <- mesh.lods) {
      assert(lod.error.isFinite && lod.error >= 0.0)
    }
  }
}
