package me.kright.prostor.model

import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

class MeshTransformerSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val waves = withTangentsAlongX(TestMeshes.waves(cells = 8))

  test("points follow the map; normals and bitangents stay those of the surface through shears and mirrors") {
    val random = Random(4)
    var mirrors = 0
    for (_ <- 0 until 100) {
      val affine = Matrix4d(Array.tabulate(16)(i => if (i < 12) random.nextGaussian() else if (i == 15) 1.0 else 0.0))
      val transformer = MeshTransformer(affine)
      val mesh = waves.transformed(affine)
      if (transformer.isMirror) mirrors += 1

      val before = waves.triangles(0)
      val after = mesh.triangles(0)
      val step = 1e-6 * mesh.sphere.r + 1e-7 * (mesh.sphere.center - Pga3dPoint.center).norm
      for (t <- 0 until before.size) {
        val expected = before(t).map(Pga3dMatrix4d.multiplyAffine(affine, _))
        val inOrder = if (transformer.isMirror) expected.copy(b = expected.c, c = expected.b) else expected
        assert((after(t).a - inOrder.a).norm < step)
        assert((after(t).b - inOrder.b).norm < step)
        assert((after(t).c - inOrder.c).norm < step)
      }

      for (i <- 0 until mesh.surface.size) {
        val tangent = Pga3dMatrix4d.multiplyAffine(affine, waves.surface.tangent(i))
        val bitangent = Pga3dMatrix4d.multiplyAffine(affine, bitangentOf(waves, i))
        val side = if (transformer.isMirror) -1.0 else 1.0
        val normal = Pga3dVector.crossRightHanded(tangent, bitangent) * (side * waves.surface.bitangentSign(i))

        assert(TestDirections.angle(mesh.surface.normal(i), normal) < 1e-3)
        assert(TestDirections.angle(mesh.surface.tangent(i), tangent) < 1e-3)
        assert(bitangentOf(mesh, i).antiDot(bitangent).i > 0)
      }
    }
    assert(mirrors > 20 && mirrors < 80)
  }

  test("normals of a mirrored mesh look to the side of its fronts") {
    val mirrored = waves.transformed(Pga3dMatrix4d.fromFrame(Pga3dPoint.center, -Pga3dVector.x, Pga3dVector.y, Pga3dVector.z))
    mirrored.triangles(0).foreachWithIndex { (triangle, t) =>
      val front = Pga3dVector.crossRightHanded(triangle.ab, triangle.ac)
      assert(front.antiDot(mirrored.surface.normal(mirrored.indices(3 * t))).i > 0)
    }
    assert(mirrored.surface.bitangentSign(0) == -waves.surface.bitangentSign(0))
  }

  test("uv, colors and versions go along, errors grow by the largest stretch") {
    val colors = ColorStream.allocate(3)
    colors.set(1, LinearColor(1, 0, 0), alpha = 1)
    val mesh = TestMeshes.triangle(
      colors = colors,
      indices = TestMeshes.indices(0, 1, 2, 0, 1, 2),
      lods = ArraySeq(MeshLod(0, 3, 0.0), MeshLod(3, 3, 0.5)))
    mesh.surface.setUv(2, 7, 8)

    val stretched = mesh.transformed(Pga3dMatrix4d.fromFrame(
      origin = Pga3dPoint(100, 0, 0),
      ox = Pga3dVector(0, 3, 0),
      oy = Pga3dVector(0, 0, 0.1),
      oz = Pga3dVector(-2, 0, 0)))

    assert((stretched.surface.u(2), stretched.surface.v(2)) == (7.0, 8.0))
    assert(stretched.colors.nn.color(1) == LinearColor(1, 0, 0))
    assert(stretched.lods(0) == mesh.lods(0))
    assert(stretched.lods(1).indexCount == 3)
    assert(Math.abs(stretched.lods(1).error - 1.5) < 1e-12)
  }

  test("the new mesh owes nothing to the arena of the old one") {
    val arena = Arena.ofShared()
    val moved = TestMeshes.triangle(colors = ColorStream.allocate(3))(using arena).transformed(Matrix4d(Array(
      1, 0, 0, 5,
      0, 1, 0, 0,
      0, 0, 1, 0,
      0, 0, 0, 1)))
    arena.close()
    assert(moved.triangles(0)(0).a == Pga3dPoint(5, 0, 0))
    assert(moved.colors.nn.alpha(0) == 0.0)
  }

  test("a map that flattens is refused") {
    val flattening = Pga3dMatrix4d.fromFrame(Pga3dPoint.center, Pga3dVector.x, Pga3dVector.zero, Pga3dVector.z)
    intercept[IllegalArgumentException](waves.transformed(flattening))
    intercept[IllegalArgumentException](waves.transformed(Matrix4d(Array.fill(16)(Double.NaN))))
  }

  test("a mesh of coarse versions alone is refused by what is wrong with it") {
    val coarse = new Mesh(waves.name, waves.positions, waves.surface, waves.hasTangents, waves.colors, waves.indices, waves.lods.map(_.copy(error = 0.1)),
      MissingVersions(ArraySeq(0.0), waves.box, waves.sphere, SeenArea.of(waves)))
    assert(intercept[IllegalArgumentException](coarse.transformed(Placement.id.toMatrix)).getMessage.nn.contains("has its coarse versions alone"))
  }

  private def bitangentOf(mesh: Mesh, i: Int): Pga3dVector =
    Pga3dVector.crossRightHanded(mesh.surface.normal(i), mesh.surface.tangent(i)) * mesh.surface.bitangentSign(i)

  private def withTangentsAlongX(mesh: Mesh): Mesh = {
    for (i <- 0 until mesh.surface.size) {
      val tangent = Pga3dVector.crossRightHanded(mesh.surface.normal(i), Pga3dVector.z)
      mesh.surface.setTangent(i, tangent, bitangentSign = if (i % 2 == 0) 1.0 else -1.0)
    }
    new Mesh(mesh.name, mesh.positions, mesh.surface, hasTangents = true, mesh.colors, mesh.indices, mesh.lods)
  }
}
