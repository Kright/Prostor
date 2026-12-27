package me.kright.prostor.model

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class VertexBoundsSuite extends AnyFunSuite {
  test("bounds follow the vertices and are those of a mesh made of them; a vertex that is not finite leaves them as they were") {
    given Arena = Arena.ofAuto()
    val random = new scala.util.Random(1)
    val mesh = TestMeshes.triangle()
    val bounds = new VertexBounds
    for (_ <- 0 until 100) {
      for (i <- 0 until 3) mesh.positions.set(i, random.nextGaussian(), random.nextGaussian() + 5, 10 * random.nextGaussian())
      bounds.find(mesh.positions, mesh)
      val fresh = TestMeshes.triangle(positions = mesh.positions)
      assert(bounds.box == fresh.box && bounds.sphere == fresh.sphere)
      assert((0 until 3).forall(i => (mesh.positions(i) - bounds.sphere.center).norm <= bounds.sphere.r * (1 + 1e-15)))
    }
    val before = (bounds.box, bounds.sphere)
    mesh.positions.set(1, 100, Double.NaN, 0)
    assert(intercept[IllegalArgumentException](bounds.find(mesh.positions, mesh)).getMessage == "mesh 'spoilt': vertex 1 is not finite, (100.0, NaN, 0.0)")
    assert((bounds.box, bounds.sphere) == before)
  }
}
