package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class VertexMergerSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val square = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 1), Pga3dPoint(1, 0, 1), Pga3dPoint(1, 0, 0))
  private val sixCorners = Array(square(0), square(1), square(2), square(0), square(2), square(3))

  test("a mesh without shared vertices gets them, its triangles stay") {
    val mesh = Mesh("square", FlatArray.from(sixCorners), Array.range(0, 6))
    val merged = VertexMerger.merge(mesh)

    assert(merged.positions.size == 4)
    assert(merged.triangles(0).toArray.toVector == mesh.triangles(0).toArray.toVector)
  }

  test("vertices in one place stay apart when normals, uv or colours differ, or tangents if there are any") {
    def merged(change: Mesh => Unit, hasTangents: Boolean = false): Int = {
      val plain = Mesh("square", FlatArray.from(sixCorners), Array.range(0, 6))
      val mesh = new Mesh("square", plain.positions, plain.surface, hasTangents, ColorStream.allocate(6), plain.indices, plain.lods)
      change(mesh)
      VertexMerger.merge(mesh).positions.size
    }

    assert(merged(_ => ()) == 4)
    assert(merged(_.surface.setNormal(3, Pga3dVector.x)) == 5)
    assert(merged(_.surface.setUv(3, 0.5, 0)) == 5)
    assert(merged(_.colors.nn.set(3, LinearColor.white, alpha = 1)) == 5)
    assert(merged(_.surface.setTangent(3, Pga3dVector.x, bitangentSign = -1), hasTangents = true) == 5)
    assert(merged(_.surface.setTangent(3, Pga3dVector.x, bitangentSign = -1), hasTangents = false) == 4)
  }

  test("a vertex that no triangle uses is gone") {
    val mesh = Mesh("with a loose vertex", FlatArray.from(Pga3dPoint(9, 9, 9) +: square), Array(1, 2, 3, 1, 3, 4))
    val merged = VertexMerger.merge(mesh)

    assert(merged.positions.size == 4)
    assert(merged.box.max == Pga3dPoint(1, 0, 1))
  }

  test("triangles with two corners in one vertex are gone, unless there are no others") {
    def merged(triangles: Int*): Mesh = {
      val normals = FlatArray.from(Array.fill(5)(Pga3dVector.y))
      VertexMerger.merge(Mesh("with lines", FlatArray.from(square :+ square(0)), triangles.toArray, normals = normals))
    }

    assert(merged(0, 4, 1, 0, 1, 2, 3, 3, 3).triangles(0).toArray.toVector == Vector(Pga3dTriangle(square(0), square(1), square(2))))
    assert(merged(0, 4, 1, 3, 3, 3).indices.size == 3)
  }

  test("each version keeps its triangles and its error, and is never empty, wherever it lies in the indices") {
    val points = FlatArray.from(sixCorners ++ sixCorners :+ Pga3dPoint(2, 0, 2) :+ Pga3dPoint(9, 9, 9))
    val normals = FlatArray.from(Array.fill(points.size)(Pga3dVector.y))
    val triangles = Array(6, 8, 12, 0, 0, 0, 0, 1, 2, 3, 4, 5, 7, 7, 7)
    val source = MeshShapes.withLods(Mesh("versions", points, triangles, normals = normals),
      MeshLod(6, 6, error = 0), MeshLod(0, 6, error = 0.25), MeshLod(12, 3, error = 4))
    val merged = VertexMerger.merge(source)

    assert(merged.lods == Vector(MeshLod(0, 6, error = 0), MeshLod(6, 3, error = 0.25), MeshLod(9, 3, error = 4)))
    assert(merged.positions.size == 5)
    assert(merged.triangles(0).toArray.toVector == source.triangles(0).toArray.toVector)
    assert(merged.triangles(1).toArray.toVector == source.triangles(1).toArray.toVector.take(1))
    assert(merged.triangles(2).toArray.toVector == source.triangles(2).toArray.toVector)
  }
}
