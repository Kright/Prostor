package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.HeightMap
import org.scalatest.funsuite.AnyFunSuite

import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq
import scala.util.Random

class LandSuite extends AnyFunSuite {
  private val island = Land(Lands.island(half = 2500, high = 300, seed = 7), water = 0)

  test("an island has mountains as high as was asked for, sea around it, and is another one by another seed") {
    val heights = for (x <- -3000 to 3000 by 25; z <- -3000 to 3000 by 25) yield island.height(x, z)
    assert(heights.max > 150 && heights.max < 330, s"${heights.max} m")
    for (i <- 0 until 64; angle = i * Math.PI / 32) assert(island.height(2600 * Math.cos(angle), 2600 * Math.sin(angle)) < -1)
    assert(island.surface(5000, 0) == 0 && island.height(5000, 0) <= -20)
    val other = Lands.island(half = 2500, high = 300, seed = 8)
    assert((0 until 100).count(i => Math.abs(other(20.0 * i, 0) - island.height(20.0 * i, 0)) > 1) > 80)
  }

  test("hills lie between 0 and their height; a level place is level and the land comes back around it") {
    val hills = Lands.hills(high = 30, seed = 3)
    val heights = for (x <- -2000 to 2000 by 20; z <- -2000 to 2000 by 20) yield hills(x, z)
    assert(heights.min > 0 && heights.max < 30 && heights.max - heights.min > 12, s"${heights.min} to ${heights.max}")
    val level = Lands.level(hills, x = 100, z = 50, radius = 80, height = 12)
    for (i <- 0 until 16) {
      val (x, z) = (Math.cos(i * 0.4), Math.sin(i * 0.4))
      assert(level(100 + 79 * x, 50 + 79 * z) == 12 && level(100 + 121 * x, 50 + 121 * z) == hills(100 + 121 * x, 50 + 121 * z))
    }
  }

  test("a point of the land has its height, a unit normal across the slope, the kind of ground and the cover") {
    val point = new LandPoint
    val slope = Land((x, _) => 0.3 * x, water = -50, cover = (_, _) => 1)
    slope.at(10, 4, point)
    val normal = Pga3dVector(-0.3, 1, 0).normalizedByNorm
    assert(point.height == slope.height(10, 4) && (point.normal - normal).norm < 1e-9)
    assert(point.kind == GroundKind.Litter && point.cover > 0.99 && point.fromRoad == Double.PositiveInfinity)

    def kindAt(height: Double, slope: Double = 0, cover: Double = 0): GroundKind = {
      Land((x, _) => height + slope * x, water = 0, cover = (_, _) => cover).at(0, 0, point)
      point.kind
    }

    assert(kindAt(50) == GroundKind.Turf && kindAt(50, cover = 1) == GroundKind.Litter && kindAt(0.5, cover = 1) == GroundKind.Sand)
    assert(kindAt(50, slope = 1) == GroundKind.Rock && kindAt(300) == GroundKind.Heath && kindAt(500) == GroundKind.Snow && kindAt(500, slope = 2) == GroundKind.Rock)
    assert(point.cover == 0)
  }

  test("a ray meets the ground where the height is that of the ray, and nothing before it") {
    val random = new Random(1)
    var met = 0
    for (_ <- 0 until 2000) {
      val (x, z) = (random.between(-2000.0, 2000.0), random.between(-2000.0, 2000.0))
      val from = Pga3dPoint(x, island.height(x, z) + random.between(0.5, 60.0), z)
      val way = Pga3dVector(random.nextGaussian(), random.nextGaussian() - 0.5, random.nextGaussian()).normalizedByNorm

      def above(far: Double): Double = from.y + way.y * far - island.height(from.x + way.x * far, from.z + way.z * far)

      val far = island.hit(from, way, within = 1500)
      if (far < Double.PositiveInfinity) {
        met += 1
        assert(Math.abs(above(far)) < 0.02, s"${above(far)} m over the ground at $far m")
      }
      val end = Math.min(far - 0.01, 1500)
      for (i <- 1 until 300; at = end * i / 300) assert(above(at) > -0.15 - 0.003 * at, s"under the ground at $at of $far m")
    }
    assert(met > 1000)
  }

  test("a ray from under the ground meets it at once, one to the sky never, one along the sea bed at the end is not told") {
    assert(island.hit(Pga3dPoint(0, -100, 0), Pga3dVector(0, 1, 0), within = 10) == 0)
    assert(island.hit(Pga3dPoint(0, 1000, 0), Pga3dVector(0, 1, 0), within = 1e5) == Double.PositiveInfinity)
    val level = Land((_, _) => 3)
    assert(Math.abs(level.hit(Pga3dPoint(0, 10, 0), Pga3dVector(0, -1, 0), within = 100) - 7) < 0.002)
    assert(level.hit(Pga3dPoint(0, 10, 0), Pga3dVector(0, -1, 0), within = 6.9) == Double.PositiveInfinity)
    assert(Math.abs(level.hit(Pga3dPoint(0, 4, 0), Pga3dVector(1, -0.001, 0).normalizedByNorm, within = 5000) - 1000) < 1.1)
  }

  test("a land of a grid is that grid, with roads on it") {
    val grid = HeightMap.around(half = 30, cell = 10)((x, z) => 0.1 * x + 0.02 * z)
    val land = Land.of(grid, roads = ArraySeq(Road.path(Array(Pga3dPoint(-10, 0, -10), Pga3dPoint(10, 0, 10)))))
    assert(Math.abs(land.wild(3, 4) - grid.height(3, 4)) < 1e-12 && land.roadLines.length == 1)
  }

  test("several threads that ask at once get the same answers") {
    val land = island.withRoads(Road.dirt(Array(Pga3dPoint(-500, 0, 0), Pga3dPoint(0, 0, 100), Pga3dPoint(500, 0, 0))), Road.path(Array(Pga3dPoint(0, 0, -300), Pga3dPoint(0, 0, 300))))

    def answer(i: Int): Double = {
      val point = new LandPoint
      land.at(-600 + 0.37 * i, 200 * Math.sin(0.01 * i), point)
      point.height + point.normalX + point.normalZ + point.kind.ordinal + point.cover + (if (point.fromRoad < 100) point.fromRoad else 100)
    }

    val alone = Array.tabulate(3000)(answer)
    val together = IntStream.range(0, 30_000).nn.parallel().nn.mapToDouble(i => answer(i % 3000)).nn.toArray.nn
    assert(together.indices.forall(i => together(i) == alone(i % 3000)))
  }
}
