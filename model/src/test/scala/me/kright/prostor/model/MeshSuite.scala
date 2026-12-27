package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere, Pga3dTriangle}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

class MeshSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val corners = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 2), Pga3dPoint(4, 0, 0), Pga3dPoint(0, 3, 0))

  test("bounds are the box and the sphere around its centre") {
    val mesh = Mesh("corner", FlatArray.from(corners), Array(0, 1, 2, 0, 2, 3))

    assert(mesh.box == Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(4, 3, 2)))
    assert(mesh.sphere == Pga3dSphere(Pga3dPoint(2, 1.5, 1), Math.sqrt(4 + 2.25 + 1)))
  }

  test("triangles are those of the asked version") {
    val mesh = TestMeshes.triangle(
      indices = TestMeshes.indices(0, 1, 2, 2, 1, 0),
      lods = ArraySeq(MeshLod(0, 6, 0.0), MeshLod(3, 3, 0.5)))
    val triangle = Pga3dTriangle(Pga3dPoint(1, 0, 0), Pga3dPoint(0, 0, 1), Pga3dPoint(0, 0, 0))

    assert(mesh.triangles(0).toArray.toVector == Vector(Pga3dTriangle(triangle.c, triangle.b, triangle.a), triangle))
    assert(mesh.triangles(1).toArray.toVector == Vector(triangle))
  }

  test("edges are there once each, of a box whose faces share no vertex too, and none is a point") {
    val box = SolidMesh.box("box", Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 2, 3)))
    val edges = box.edges(0).toArray
    assert(box.positions.size == 24 && edges.length == 12 + 6)
    assert(edges.map(edge => Set(edge.a, edge.b)).toSet.size == edges.length)
    assert(edges.map(_.magnitude).sorted.take(12).toVector == Vector(1, 1, 1, 1, 2, 2, 2, 2, Math.sqrt(5), Math.sqrt(5), 3, 3))

    assert(Mesh("a line", FlatArray.from(corners), Array(0, 0, 1)).edges(0).size == 1)
  }

  test("without normals a vertex takes the mean of its triangles by their areas") {
    val mesh = Mesh("corner", FlatArray.from(corners), Array(0, 1, 2, 0, 3, 2))

    assertDirection(mesh.surface.normal(1), Pga3dVector.y)
    assertDirection(mesh.surface.normal(3), -Pga3dVector.z)
    assertDirection(mesh.surface.normal(0), Pga3dVector(0, 8, -12))
  }

  test("degenerate triangles do not spoil normals, a vertex with nothing else gets +z") {
    val line = Array(Pga3dPoint(10, 0, 0), Pga3dPoint(11, 0, 0), Pga3dPoint(12, 0, 0))
    val mesh = Mesh("with a line", FlatArray.from(corners ++ line), Array(0, 1, 2, 0, 0, 1, 1, 1, 1, 4, 5, 6))

    for (vertex <- 0 until 3) {
      assertDirection(mesh.surface.normal(vertex), Pga3dVector.y)
    }
    for (vertex <- 3 until 7) {
      assertDirection(mesh.surface.normal(vertex), Pga3dVector.z)
    }
  }

  test("given normals are kept") {
    val normals = FlatArray.from(Array.fill(4)(Pga3dVector(0, -2, 0)))
    val mesh = Mesh("corner", FlatArray.from(corners), Array(0, 1, 2), normals = normals)
    assertDirection(mesh.surface.normal(0), -Pga3dVector.y)
  }

  test("a mesh of 65537 vertices has 32-bit indices, one of 65536 has 16-bit ones") {
    for ((vertexCount, wide) <- Vector((65536, false), (65537, true))) {
      val points = FlatArray[Pga3dPoint](vertexCount)
      points(vertexCount - 1) = Pga3dPoint(1, 0, 0)
      val mesh = Mesh("many", points, Array(0, 1, vertexCount - 1))
      assert(mesh.indices.wide == wide)
      assert(mesh.triangles(0)(0).c == Pga3dPoint(1, 0, 0))
    }
  }

  test("a wild index is refused, whether it fits its stream or not") {
    refused("index 2 is 3, there are 3 vertices")(TestMeshes.triangle(indices = TestMeshes.indices(0, 1, 3)))
    refused("index 2 is 70000")(Mesh("wild", FlatArray.from(corners), Array(0, 1, 70_000)))
    refused("index 1 is -1")(Mesh("wild", FlatArray.from(corners), Array(0, -1, 2)))
    refused("index 1 is -1, there are 65537 vertices")(Mesh("wild", FlatArray[Pga3dPoint](65537), Array(0, -1, 2)))
  }

  test("a position that is not finite, as Float too, is refused") {
    for (wrong <- Vector(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity, 1e39);
         point <- Vector(Pga3dPoint(wrong, 0, 0), Pga3dPoint(0, wrong, 0), Pga3dPoint(0, 0, wrong))) {
      refused("vertex 2 is not finite") {
        Mesh("infinite", FlatArray.from(corners.updated(2, point)), Array(0, 1, 2))
      }
    }
  }

  test("streams of different lengths are refused") {
    refused("3 positions, but surface of 2 vertices")(TestMeshes.triangle(surface = SurfaceStream.allocate(2)))
    refused("3 positions, but 4 colors")(TestMeshes.triangle(colors = ColorStream.allocate(4)))
    refused("4 positions, but 1 uvs")(Mesh("short", FlatArray.from(corners), Array(0, 1, 2), uvs = FlatArray[Uv](1)))
    refused("4 positions, but 1 normals") {
      Mesh("short", FlatArray.from(corners), Array(0, 1, 2), normals = FlatArray[Pga3dVector](1))
    }
    refused("no vertices")(Mesh("empty", FlatArray[Pga3dPoint](0), Array.empty[Int]))
  }

  test("a version outside of the indices, empty, cutting a triangle or better than the one before is refused") {
    val six = TestMeshes.indices(0, 1, 2, 2, 1, 0)
    def withLods(lods: MeshLod*): Mesh = TestMeshes.triangle(indices = six, lods = lods.to(ArraySeq))

    refused("no lods")(withLods())
    refused("outside of 6 indices")(withLods(MeshLod(3, 6, 0.0)))
    refused("outside of 6 indices")(withLods(MeshLod(Int.MaxValue - 1, 3, 0.0)))
    refused("outside of 6 indices")(withLods(MeshLod(-3, 3, 0.0)))
    refused("empty")(withLods(MeshLod(0, 0, 0.0)))
    refused("cuts a triangle")(withLods(MeshLod(0, 4, 0.0)))
    refused("cuts a triangle")(withLods(MeshLod(1, 3, 0.0)))
    refused("lod 0: its error is 0.1")(withLods(MeshLod(0, 6, 0.1)))
    refused("lod 1: its error is NaN")(withLods(MeshLod(0, 6, 0.0), MeshLod(0, 3, Double.NaN)))
    refused("lod 2: its error is 0.1")(withLods(MeshLod(0, 6, 0.0), MeshLod(0, 3, 0.2), MeshLod(0, 3, 0.1)))
  }

  test("memory that other threads or native code cannot read is refused") {
    val confined = Arena.ofConfined()
    try {
      refused("Arena.ofConfined")(TestMeshes.triangle()(using confined))
      refused("colors")(TestMeshes.triangle(colors = ColorStream.allocate(3)(using confined)))
    } finally {
      confined.close()
    }
    refused("on the heap")(TestMeshes.triangle(positions = PositionStream(MemorySegment.ofArray(new Array[Float](9)))))
  }

  test("a mesh cannot be read after its arena is closed") {
    val arena = Arena.ofShared()
    val mesh = TestMeshes.triangle()(using arena)
    arena.close()
    intercept[IllegalStateException](mesh.triangles(0))
  }

  private def assertDirection(actual: Pga3dVector, expected: Pga3dVector): Unit =
    assert(TestDirections.angle(actual, expected) < 5e-5, s"$actual is not along $expected")

  private def refused(message: String)(make: => Mesh): Unit = {
    val error = intercept[IllegalArgumentException](make)
    assert(error.getMessage.nn.contains(message))
  }
}
