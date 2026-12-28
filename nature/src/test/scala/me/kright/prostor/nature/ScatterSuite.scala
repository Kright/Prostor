package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.nature.plant.WoodsPlan
import org.scalatest.funsuite.AnyFunSuite

import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq
import scala.util.Random

class ScatterSuite extends AnyFunSuite {
  private val land = Land(Lands.hills(high = 30, seed = 3)).withRoads(Road.dirt(Array(Pga3dPoint(-400, 0, 0), Pga3dPoint(400, 0, 30))))

  private def box(x: Double, z: Double, side: Double): Pga3dAABB = Pga3dAABB(Pga3dPoint(x, -100, z), Pga3dPoint(x + side, 100, z + side))

  private def places(box: Pga3dAABB, seed: Int = 1)(chance: LandPoint => Double): Set[(Double, Double)] = {
    val found = Scatter(land, spacing = 5, seed)(box)(chance)
    (0 until found.size).map(i => (found(i).pose.origin.x, found(i).pose.origin.z)).toSet
  }

  test("what is scattered in two halves of a box is what is scattered in all of it, and another seed scatters otherwise") {
    val all = places(box(-100, -100, 200))(_ => 0.5)
    val parts = for (x <- Seq(-100, 0); z <- Seq(-100, 0)) yield places(box(x, z, 100))(_ => 0.5)
    assert(all == parts.reduce(_ ++ _) && parts.map(_.size).sum == all.size)
    assert(Math.abs(all.size - 800) < 90, all.size)
    assert(places(box(-100, -100, 200), seed = 2)(_ => 0.5).intersect(all).isEmpty)
    assert(places(box(-100, -100, 200))(_ => 0).isEmpty)
  }

  test("things stand on the ground, apart from each other, where the chance is") {
    val found = Scatter(land, spacing = 5, seed = 1)(box(-150, -150, 300))(point => if (point.fromRoad < 6) 0 else 1)
    val points = ArraySeq.tabulate(found.size)(found(_).pose.origin)
    val point = new LandPoint
    for (place <- points) {
      land.at(place.x, place.z, point)
      assert(Math.abs(place.y - point.height) < 1e-9 && point.fromRoad >= 6)
    }
    for (a <- points.take(400); b <- points if a ne b) assert(Math.hypot(a.x - b.x, a.z - b.z) > 5 / 3.0)
    assert(ArraySeq.tabulate(found.size)(found(_).scale).forall(scale => scale >= 0.7 && scale <= 1.3))
  }

  private def around(plan: WoodsPlan, x: Double, z: Double, radius: Double): Set[(Double, Double, String, Double)] = {
    val found = Set.newBuilder[(Double, Double, String, Double)]
    plan.blocks.around(x, z, radius)(plant => if (Math.hypot(plant.place.x - x, plant.place.z - z) <= radius) found += ((plant.place.x, plant.place.z, plant.kind.name, plant.scale)))
    found.result()
  }

  test("a wood is the same whatever is asked first, by many threads at once, and after its blocks were forgotten") {
    val random = new Random(1)
    val asked = ArraySeq.fill(300)((random.between(-3000.0, 3000.0), random.between(-3000.0, 3000.0), random.between(1.0, 90.0)))
    val wood = new WoodsPlan(land, WoodsLook())
    val inOrder = asked.map((x, z, radius) => around(new WoodsPlan(land, WoodsLook()), x, z, radius))
    val atOnce = new Array[Set[(Double, Double, String, Double)]](asked.size)
    IntStream.range(0, asked.size).parallel().forEach { i =>
      val (x, z, radius) = asked(i)
      atOnce(i) = around(wood, x, z, radius)
    }
    assert(inOrder.map(_.size).sum > 5000 && inOrder.zip(atOnce).forall(_ == _))
    assert(asked.reverse.map((x, z, radius) => around(wood, x, z, radius)) == inOrder.reverse)
  }

  test("trees stand by the cover with a few gaps, off roads, bushes at the edges, and by the shares of their kinds") {
    val half = Land((_, _) => 20, cover = (x, _) => if (x < 0) 0 else 0.5 + x / 2000).withRoads(Road.dirt(Array(Pga3dPoint(500, 0, -900), Pga3dPoint(500, 0, 900))))
    val plan = new WoodsPlan(half, WoodsLook(kinds = ArraySeq(PlantKind.oak -> 3.0, PlantKind.birch -> 1.0, PlantKind.bush -> 1.0)))
    val plants = around(plan, 500, 0, 490)
    val (low, tall) = plants.partition(_._3 == "bush")
    val expected = Math.PI * 490 * 490 * 0.75 / (6.5 * 6.5)
    assert(tall.size > 0.75 * expected && tall.size < 0.92 * expected, s"${tall.size} trees, $expected without gaps")
    assert(tall.forall(plant => Math.abs(plant._1 - 500) > 4) && around(plan, -500, 0, 490).isEmpty)
    val oaks = tall.count(_._3 == "oak") / tall.size.toDouble
    assert(oaks > 0.6 && oaks < 0.88 && low.size > 100, s"$oaks oaks, ${low.size} bushes")
  }
}
