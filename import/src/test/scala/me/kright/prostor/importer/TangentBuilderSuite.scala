package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Mesh, Uv}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class TangentBuilderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  /** a wall in the plane z = 0 that looks at +z, the image upright on its right half and mirrored on the left one */
  private def mirroredWall: Mesh = {
    val points = for (x <- Array(-1, 0, 1); y <- Array(0, 1)) yield Pga3dPoint(x, y, 0)
    val uvs = points.map(p => Uv(Math.abs(p.x), 1 - p.y))
    Mesh("wall", FlatArray.from(points), Array(0, 2, 3, 0, 3, 1, 2, 4, 5, 2, 5, 3), FlatArray.from(uvs))
  }

  test("the tangent goes with u, the bitangent against v: up on an upright image, as glTF asks") {
    val wall = TangentBuilder.build(mirroredWall)

    assert(wall.hasTangents)
    for (corner <- 0 until wall.indices.size) {
      val vertex = wall.indices(corner)
      val center = wall.triangles(0)(corner / 3).center
      assertNear(wall.surface.tangent(vertex), Pga3dVector(Math.signum(center.x), 0, 0))
      assertNear(bitangent(wall, vertex), Pga3dVector(0, 1, 0))
    }
  }

  test("vertices on the line of the mirror become two, others stay one") {
    assert(mirroredWall.positions.size == 6)
    assert(TangentBuilder.build(mirroredWall).positions.size == 8)
  }

  test("on a curved surface they agree with the derivatives of uv in every triangle") {
    for (mirrorU <- Vector(1.0, -1.0); mirrorV <- Vector(1.0, -1.0)) {
      val hills = MeshShapes.terrain(cells = 40, minX = 0, minZ = 0, side = 2, (x, z) => 0.2 * Math.sin(3 * x) * Math.cos(2 * z))
      for (vertex <- 0 until hills.surface.size) {
        hills.surface.setUv(vertex, mirrorU * hills.surface.u(vertex), mirrorV * hills.surface.v(vertex))
      }
      val mesh = TangentBuilder.build(hills)

      mesh.triangles(0).foreachWithIndex { (triangle, t) =>
        val (alongU, alongV) = derivatives(mesh, triangle, t)
        for (corner <- 0 until 3) {
          val vertex = mesh.indices(3 * t + corner)
          assert(mesh.surface.tangent(vertex).antiDotI(alongU.normalizedByNorm) > 0.98)
          assert(bitangent(mesh, vertex).antiDotI(alongV.normalizedByNorm) < -0.98)
        }
      }
    }
  }

  test("positions, normals and uv of every corner stay") {
    val hills = MeshShapes.terrain(cells = 10, minX = 0, minZ = 0, side = 2, MeshShapes.noisy)
    val mesh = TangentBuilder.build(hills)

    for (corner <- 0 until hills.indices.size) {
      val before = hills.indices(corner)
      val after = mesh.indices(corner)
      assert(mesh.positions(after) == hills.positions(before))
      assert(mesh.surface.normal(after) == hills.surface.normal(before))
      assert(mesh.surface.u(after) == hills.surface.u(before) && mesh.surface.v(after) == hills.surface.v(before))
    }
  }

  test("without uv a tangent is still across its normal, whatever the normal is") {
    MeshAssertions.assertSound(TangentBuilder.build(MeshShapes.sphere(rings = 20)))
    MeshAssertions.assertSound(TangentBuilder.build(MeshShapes.flatShaded(cube)))
  }

  private def cube: Mesh = {
    val points = Array.tabulate(8)(i => Pga3dPoint(i & 1, (i >> 1) & 1, i >> 2))
    Mesh("cube", FlatArray.from(points), triangles = Array(
      0, 2, 3, 0, 3, 1, 4, 5, 7, 4, 7, 6, 0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3, 0, 4, 6, 0, 6, 2, 1, 3, 7, 1, 7, 5))
  }

  private def derivatives(mesh: Mesh, triangle: Pga3dTriangle, t: Int): (Pga3dVector, Pga3dVector) = {
    val uvs = Vector.tabulate(3)(corner => Uv(mesh.surface.u(mesh.indices(3 * t + corner)), mesh.surface.v(mesh.indices(3 * t + corner))))
    val (du1, dv1) = (uvs(1).u - uvs(0).u, uvs(1).v - uvs(0).v)
    val (du2, dv2) = (uvs(2).u - uvs(0).u, uvs(2).v - uvs(0).v)
    val determinant = du1 * dv2 - du2 * dv1
    ((triangle.ab * dv2 - triangle.ac * dv1) * (1 / determinant), (triangle.ac * du1 - triangle.ab * du2) * (1 / determinant))
  }

  private def bitangent(mesh: Mesh, vertex: Int): Pga3dVector =
    Pga3dVector.crossRightHanded(mesh.surface.normal(vertex), mesh.surface.tangent(vertex)) * mesh.surface.bitangentSign(vertex)

  private def assertNear(actual: Pga3dVector, expected: Pga3dVector): Unit =
    assert((actual - expected).norm < 1e-3)

  test("each version has the tangents it would have alone") {
    val hills = MeshShapes.terrain(cells = 40, minX = 0, minZ = 0, side = 2, MeshShapes.noisy)
    val versions = LodBuilder.build(hills)
    val built = TangentBuilder.build(versions)

    assert(versions.lods.size > 3 && built.lods == versions.lods)
    for (lod <- versions.lods) {
      val alone = TangentBuilder.build(MeshShapes.withLods(versions, lod.copy(error = 0)))
      for (i <- 0 until lod.indexCount) {
        val vertex = built.indices(lod.firstIndex + i)
        val same = alone.indices(i)
        assert(built.positions(vertex) == alone.positions(same))
        assert(built.surface.tangent(vertex) == alone.surface.tangent(same))
        assert(built.surface.bitangentSign(vertex) == alone.surface.bitangentSign(same))
      }
    }
  }
}
