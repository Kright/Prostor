package me.kright.prostor.nature.ground

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.*

import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class RayGridSuite extends AnyFunSuite {
  private def measured(land: Land, number: Int, x: Double, z: Double): MeasuredGrid = new MeasuredGrid(land, number, x, z)

  /** the least and the mean metres from the mesh up to the land, each over places of its cells at random */
  private def below(grid: MeasuredGrid, random: Random, count: Int = 4000)(land: (Double, Double) => Double): (least: Double, mean: Double) = {
    val all = Array.fill(count) {
      val (x, z) = grid.placeIn(random)
      land(x, z) - grid.height(x, z)
    }
    (least = all.min, mean = all.sum / count)
  }

  private val valley = Land(Lands.island(half = 2500, high = 480, seed = 7), water = 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true))
  private val gorge = Land((x, z) => 40 + 4 * Math.sin(z / 40) - 26 * Math.exp(-(x + 0.2 * z) * (x + 0.2 * z) / 700))
    .withRoads(Road.asphalt(Array(Pga3dPoint(-160, 0, -40), Pga3dPoint(-60, 0, -10), Pga3dPoint(40, 0, 0), Pga3dPoint(110, 0, 50)), bridges = ArraySeq(Bridge(Pga3dPoint(-46, 0, -8), Pga3dPoint(50, 0, 4)))))

  /** lowered by `deep` in a strip that bends, between banks of 77 degrees */
  private def strip(wide: Double, deep: Double, seed: Int): Land = {
    val hills = Lands.hills(high = 40, seed)
    Land { (x, z) =>
      val aside = Math.abs(x - 40 * Math.sin(z / 60)) / Math.hypot(1, 40.0 / 60 * Math.cos(z / 60))
      hills(x, z) - deep * (1 - Math.clamp((aside - wide / 2) / (deep / Math.tan(Math.toRadians(77))), 0.0, 1.0))
    }
  }

  test("nowhere is the mesh over the land, over its roads or over the ground of a plot, whatever the cells") {
    val strips = for (seed <- 1 to 6; wide <- Seq(5.0, 7.0, 10.0); deep <- Seq(0.3, 1.0, 3.0)) yield s"strip $wide $deep" -> strip(wide, deep, seed)
    val lands = Seq("hills" -> Land(Lands.hills(high = 60, seed = 3)), "valley" -> valley, "gorge" -> gorge, "ribbon" -> Ribbon.land, "yards" -> Yards.land) ++ strips
    val random = new Random(5)
    val worst = for ((name, land) <- lands; number <- 0 until RayGrid.count) yield {
      val least = (0 until 6).map { _ =>
        val (x, z) = if (name == "yards") (random.between(-60.0, 60.0), random.between(-60.0, 60.0)) else if (name == "ribbon") (random.between(-150.0, 150.0), random.between(0.0, 400.0))
          else if (name == "valley") (random.between(-300.0, 300.0), random.between(200.0, 400.0)) else (random.between(-60.0, 60.0), random.between(-60.0, 60.0))
        below(measured(land, number, x, z), random)(land.height).least
      }.min
      (name, number, least)
    }
    for ((name, number, least) <- worst.sortBy(_._3).take(8)) info(f"$name, cells of ${1 << number} m: $least%.3f m")
    for ((name, number, least) <- worst) assert(least > 0, s"$name, cells of ${1 << number} m")
  }

  test("on hills it lies lower by little: 0.2 m at most on the average with cells of 1 and 2 m, a metre and a half with those of 16") {
    val land = Land(Lands.hills(high = 60, seed = 3))
    val random = new Random(6)
    val means = (0 until RayGrid.count).map(number => below(measured(land, number, 40, 20), random)(land.height).mean)
    info(means.map(mean => f"$mean%.2f").mkString(", "))
    assert(means(0) < 0.1 && means(1) < 0.2 && means(4) < 1.5)
  }

  test("a corner is the same to the bit in grids that begin elsewhere") {
    for (land <- Seq(valley, Yards.land); number <- 0 until RayGrid.count) {
      val (one, other) = (measured(land, number, 0, 260), measured(land, number, 8 << number, 260 - (4 << number)))
      for (j <- 4 until 33; i <- 0 until 25) {
        val (a, b) = ((j - 4) * RayGrid.corners + i + 8, j * RayGrid.corners + i)
        for (values <- Seq[RayGrid => Array[Double]](_.heights, _.ups, _.fallX, _.fallZ)) assert(values(one.grid)(a) == values(other.grid)(b))
      }
    }
  }

  test("the place where the light is asked is over the land, and by less than the cells are uneven") {
    val land = Land(Lands.hills(high = 60, seed = 3))
    val random = new Random(7)
    for (number <- 0 until RayGrid.count) {
      val grid = measured(land, number, 40, 20)
      val over = Array.fill(4000) {
        val (x, z) = grid.placeIn(random)
        grid.litHeight(x, z) - land.height(x, z)
      }
      info(f"cells of ${1 << number} m: ${over.min}%.2f to ${over.max}%.2f m")
      assert(over.min > 0 && over.max < 0.2 + 0.25 * (1 << number))
    }
  }
}
