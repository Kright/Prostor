package me.kright.prostor.model

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.util.Random

class HeightMapSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private def hill(x: Double, z: Double): Double = 20 * Math.sin(x / 30) * Math.cos(z / 40) + 0.1 * x

  private val hills = HeightMap.around(half = 100, cell = 4)(hill)

  test("a square around zero has its heights where they were asked for, whole cells to each side") {
    assert(hills.x == -100 && hills.z == -100 && hills.rows == 51 && hills.columns == 51)
    for (x <- -100 to 100 by 4; z <- -100 to 100 by 4) assert(Math.abs(hills.height(x, z) - hill(x, z)) < 1e-9)
    val wider = HeightMap.around(half = 10, cell = 3)((x, _) => x)
    assert(wider.x == -12 && wider.columns == 9)
  }

  test("a height is that of the triangle which is drawn there") {
    val random = new Random(3)
    for (mesh <- hills.tiles("land", cells = 20); triangle <- mesh.triangles(lod = 0).toArray) {
      val (a, b) = (random.nextDouble(), random.nextDouble())
      val (u, v) = if (a + b < 1) (a, b) else (1 - a, 1 - b)
      val point = triangle.a + triangle.ab * u + triangle.ac * v
      assert(Math.abs(hills.height(point.x, point.z) - point.y) < 1e-4)
      assert(Pga3dVector.crossRightHanded(triangle.ab, triangle.ac).y > 0)
    }
  }

  test("tiles cover it all once, and at a common edge have the same places, normals and uv") {
    val tiles = hills.tiles("land", cells = 20)
    assert(tiles.map(_.name).distinct.size == 9)
    assert(tiles.map(_.lods(0).indexCount / 6).sum == 50 * 50)
    val vertices = tiles.flatMap(mesh => (0 until mesh.positions.size).map(i => mesh.positions(i) -> (mesh.surface.normal(i), mesh.surface.u(i), mesh.surface.v(i))))
    val byPlace = vertices.groupMap(_._1)(_._2)
    assert(byPlace.size == 51 * 51 && byPlace.values.forall(_.distinct.size == 1) && byPlace.values.exists(_.size == 4))
  }

  test("a normal is as steep as the ground, and is what the vertices have") {
    val slope = HeightMap.around(half = 10, cell = 1)((x, _) => x)
    assert((slope.normal(3.3, -2.1) - Pga3dVector(-1, 1, 0).normalizedByNorm).norm < 1e-9)
    assert((slope.normal(-10, 10) - slope.normal(0, 0)).norm < 1e-9)
    val mesh = hills.tiles("land")(0)
    for (i <- 0 until mesh.positions.size by 7) {
      val place = mesh.positions(i)
      assert((hills.normal(place.x, place.z) - mesh.surface.normal(i)).norm < 1e-3)
    }
  }

  test("beyond the grid the ground goes on level") {
    assert(hills.height(500, 0) == hills.height(100, 0) && hills.height(-500, 900) == hills.height(-100, 100))
  }

  test("heights of a file: rows go along +z, columns along +x") {
    val read = ArrayView2dFlat(Array(0.0, 1.0, 2.0, 10.0, 11.0, 12.0), 2, 3)
    val map = new HeightMap(x = 5, z = 7, cell = 2, read)
    assert(map.height(9, 7) == 2 && map.height(5, 9) == 10 && map.height(6, 8) == 5.5)
  }

  test("what is no ground is refused with its numbers") {
    assert(intercept[IllegalArgumentException](HeightMap.around(10, 1)((x, z) => if (x == 3 && z == -10) Double.NaN else 0)).getMessage.nn.contains("row 0, column 13 is NaN"))
    assert(intercept[IllegalArgumentException](HeightMap.around(10, 0)((_, _) => 0)).getMessage.nn.contains("by 0.0 m"))
  }

  test("colours by place and normal, on what is shared with the mesh before") {
    val mesh = hills.tiles("land")(0)
    val colored = mesh.colored((place, normal) => if (normal.y > 0.9) LinearColor(0, 1, 0) else LinearColor(Math.min(1, Math.abs(place.y) / 30), 0, 0))
    assert((colored.positions eq mesh.positions) && (colored.surface eq mesh.surface))
    for (i <- 0 until mesh.positions.size) assert((colored.colors.nn.color(i).g == 1) == (mesh.surface.normal(i).y > 0.9))
  }
}
