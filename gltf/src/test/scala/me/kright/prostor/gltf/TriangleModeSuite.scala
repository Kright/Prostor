package me.kright.prostor.gltf

import org.scalatest.funsuite.AnyFunSuite

class TriangleModeSuite extends AnyFunSuite {
  private def triangles(mode: TriangleMode, vertices: Int): Vector[Vector[Int]] =
    Vector.tabulate(mode.cornerCount(vertices).toInt)(mode.vertex).grouped(3).toVector

  test("strips and fans are the triangles of the specification") {
    assert(triangles(TriangleMode.Separate, 6) == Vector(Vector(0, 1, 2), Vector(3, 4, 5)))
    assert(triangles(TriangleMode.Strip, 6) == Vector(Vector(0, 1, 2), Vector(1, 3, 2), Vector(2, 3, 4), Vector(3, 5, 4)))
    assert(triangles(TriangleMode.Fan, 5) == Vector(Vector(1, 2, 0), Vector(2, 3, 0), Vector(3, 4, 0)))
  }

  test("fewer than three vertices make no strip and no fan") {
    for (mode <- Vector(TriangleMode.Strip, TriangleMode.Fan); vertices <- 0 to 2) {
      assert(mode.cornerCount(vertices) == 0)
    }
  }
}
