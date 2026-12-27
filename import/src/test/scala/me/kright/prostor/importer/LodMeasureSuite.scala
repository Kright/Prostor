package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.leaves.ShownTriangles
import me.kright.prostor.model.{Mesh, Uv}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class LodMeasureSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  /** 2 m wide, 6 m long, of two triangles; its texture is 2 m a unit */
  private def strip(turned: Double = 0, movedU: Double = 0): Mesh = {
    val points = Array(Pga3dPoint(-1, 0, 0), Pga3dPoint(-1, 0, 6), Pga3dPoint(1, 0, 6), Pga3dPoint(1, 0, 0))
    Mesh("strip", FlatArray.from(points), Array(0, 1, 2, 0, 2, 3), FlatArray.from(points.map(p => Uv(p.x / 2 + movedU, p.z / 2))),
      FlatArray.from(points.map(_ => Pga3dVector(Math.sin(turned), Math.cos(turned), 0))))
  }

  private def shown(mesh: Mesh): ShownTriangles = ShownTriangles(mesh, WideIndices.of(mesh, lod = 0))

  private def error(first: Mesh, version: Mesh): Double = LodMeasure(shown(first)).error(shown(version))

  test("a version that shows the same has no error") {
    assert(error(strip(), strip()) < 1e-6)
    val sphere = MeshShapes.sphere(rings = 20)
    assert(error(sphere, sphere) < 1e-6)
  }

  test("a texture that has moved is an error of as many metres") {
    assert(Math.abs(error(strip(), strip(movedU = 0.05)) - 0.1) < 1e-6)
  }

  test("a turned normal is as large an error as the way of the edges, were the triangle turned so about its middle") {
    val width = 2 * 6 / Math.hypot(2, 6)
    for (angle <- Vector(0.01, 0.1, 1.0)) {
      val way = width / 2 * 2 * Math.sin(angle / 2)
      assert(Math.abs(error(strip(), strip(turned = angle)) - way) < 1e-4)
    }
  }

  test("what is wrong inside of a triangle is an error of its width and no more") {
    val width = 2 * 6 / Math.hypot(2, 6)
    assert(Math.abs(error(strip(), strip(movedU = 100)) - width) < 1e-6)
    assert(Math.abs(error(strip(), strip(turned = Math.PI, movedU = 100)) - width) < 1e-6)
  }

  test("a uv that has no area, or is no number, is not compared") {
    for (u <- Vector(0.0, Double.NaN, Double.PositiveInfinity)) {
      val points = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 1), Pga3dPoint(1, 0, 1))
      val mesh = Mesh("no texture", FlatArray.from(points), Array(0, 1, 2), FlatArray.from(points.map(_ => Uv(u, 0))))
      assert(shown(mesh).metresPerUv == 0.0)
      assert(error(mesh, mesh) < 1e-6)
    }
  }

  test("a large face that is lost counts, few as its triangles are, and so do many small ones, small as their area is") {
    val face = strip()
    val far = MeshShapes.sphere(rings = 30)
    for (i <- 0 until far.positions.size) far.positions.set(i, 0.02 * far.positions.x(i), 3 + 0.02 * far.positions.y(i), 0.02 * far.positions.z(i))
    val both = MeshShapes.joined(face, far)
    assert(error(both, version = far) > 1)
    assert(error(both, version = face) > 1)
  }
}
