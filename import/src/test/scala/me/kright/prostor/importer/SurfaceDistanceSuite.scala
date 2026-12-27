package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.leaves.{ShownPoint, ShownTriangles}
import me.kright.prostor.model.{Mesh, Uv}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

class SurfaceDistanceSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  test("the tree finds what a search through all triangles does, for any number of them, whatever they show") {
    val random = Random(7)
    for (count <- (1 to 20) ++ Vector(33, 100, 1001)) {
      val version = shown(Array.fill(count)(randomTriangle(random)), () => randomVector(random), () => Uv(random.nextDouble(), random.nextDouble()))
      val distance = SurfaceDistance(version, metresPerUv = 0.1)
      for (_ <- 0 until 50) {
        val point = ShownPoint(randomPoint(random, size = 3), randomVector(random).normalizedByNorm, random.nextDouble(), random.nextDouble(), area = 1)
        val searched = (0 until count).map(version.differenceSquare(_, point, metresPerUv = 0.1)).min
        assert(distance.to(point) == Math.sqrt(searched))
      }
    }
  }

  test("where the same is shown it is the distance") {
    val random = Random(8)
    val triangles = Array.fill(100)(randomTriangle(random))
    val distance = SurfaceDistance(plain(triangles), metresPerUv = 1)
    for (_ <- 0 until 100) {
      val point = randomPoint(random, size = 3)
      assert(Math.abs(distance.to(up(point)) - triangles.map(_.distanceTo(point)).min) < 1e-6)
    }
  }

  test("triangles in one place, of no area, and points on the surface are nothing special") {
    val place = Pga3dPoint(1, 2, 3)
    val same = SurfaceDistance(plain(Array.fill(1000)(Pga3dTriangle(place, place, place))), metresPerUv = 1)

    assert(same.to(up(place)) == 0.0)
    assert(same.to(up(Pga3dPoint(1, 2, 5))) == 2.0)
  }

  test("a percentile is the least distance that holds for so many of the points and for such a share of their area") {
    val floor = SurfaceDistance(plain(Array(Pga3dTriangle(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 9), Pga3dPoint(9, 0, 0)))), metresPerUv = 1)
    def heights(count: Int, area: Int => Double): ArraySeq[ShownPoint] =
      ArraySeq.tabulate(count)(i => up(Pga3dPoint(1, i + 1, 1), area(i)))

    assert(floor.percentile(heights(200, area = _ => 1), share = 0.99) == 198.0)
    assert(floor.percentile(heights(10, area = _ => 1), share = 0.99) == 10.0)
    assert(floor.percentile(heights(1, area = _ => 0), share = 0.99) == 1.0)
    assert(floor.percentile(heights(200, area = i => if (i == 199) 100 else 1), share = 0.99) == 200.0)
    assert(floor.percentile(heights(200, area = i => if (i == 0) 1e6 else 1), share = 0.99) == 198.0)
  }

  test("where all triangles cross each other a percentile is found by fewer points, and is nearly the same") {
    val random = Random(3)
    def cornerOfCube(): Pga3dPoint = Pga3dPoint(random.nextDouble(), random.nextDouble(), random.nextDouble())
    val crossing = SurfaceDistance(plain(Array.fill(20_000)(Pga3dTriangle(cornerOfCube(), cornerOfCube(), cornerOfCube()))), metresPerUv = 1)
    val points = ArraySeq.fill(20_000)(up(cornerOfCube()))

    val percentile = crossing.percentile(points, share = 0.99)
    assert(crossing.visitedNodes < 25_000_000)

    val few = Array.tabulate(2000)(i => crossing.to(points(10 * i))).sorted
    assert(percentile > few(1950) && percentile < few(1995))
  }

  private def shown(triangles: Array[Pga3dTriangle], normal: () => Pga3dVector, uv: () => Uv): ShownTriangles = {
    val corners = triangles.flatMap(_.vertices)
    val mesh = Mesh("triangles", FlatArray.from(corners), Array.range(0, corners.length), FlatArray.from(corners.map(_ => uv())),
      FlatArray.from(corners.map(_ => normal())))
    ShownTriangles(mesh, WideIndices.of(mesh, lod = 0))
  }

  private def plain(triangles: Array[Pga3dTriangle]): ShownTriangles =
    shown(triangles, () => Pga3dVector.y, () => Uv(0, 0))

  /** shows what `plain` does */
  private def up(place: Pga3dPoint, area: Double = 1): ShownPoint =
    ShownPoint(place, Pga3dVector.y, u = 0, v = 0, area)

  private def randomVector(random: Random): Pga3dVector =
    Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian())

  private def randomPoint(random: Random, size: Double): Pga3dPoint =
    Pga3dPoint(size * random.nextGaussian(), size * random.nextGaussian(), size * random.nextGaussian())

  private def randomTriangle(random: Random): Pga3dTriangle = {
    val center = randomPoint(random, size = 2)
    def corner(): Pga3dPoint = center + (randomPoint(random, size = 0.3) - Pga3dPoint(0, 0, 0))
    Pga3dTriangle(corner(), corner(), corner())
  }
}
