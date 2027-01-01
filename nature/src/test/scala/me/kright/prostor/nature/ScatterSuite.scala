package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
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
    plan.near(x, z, radius)(plant => found += ((plant.place.x, plant.place.z, plant.kind.name, plant.scale)))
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

  test("trunks stand as near to a road and to a plot as the limits of the land let them, so that crowns meet over it") {
    val across = Array(Pga3dPoint(-400, 0, 0), Pga3dPoint(400, 0, 160), Pga3dPoint(400, 0, 170), Pga3dPoint(-400, 0, 10))

    def nearest(limits: GroundLimits): (road: Double, plot: Double) = {
      val land = Land((_, _) => 20, cover = (_, _) => 1, limits = limits).withRoads(Road.asphalt(Array(Pga3dPoint(-500, 0, -60), Pga3dPoint(500, 0, 60)))).withPlots(new Plot(across))
      val point = new LandPoint
      var road, plot = Double.PositiveInfinity
      new WoodsPlan(land, WoodsLook(kinds = ArraySeq(PlantKind.oak -> 1.0))).near(0, 30, radius = 390) { tree =>
        land.at(tree.place.x, tree.place.z, point)
        road = Math.min(road, point.fromRoad)
        plot = Math.min(plot, point.fromPlot)
      }
      (road, plot)
    }

    val (usual, near) = (nearest(GroundLimits()), nearest(GroundLimits(crownsFrom = 0.7, crownsWhole = 2)))
    assert(usual.road > 2.5 && usual.road < 5 && usual.plot > 2.5 && usual.plot < 5, usual)
    assert(near.road > 0.7 && near.road < 2 && near.plot > 0.7 && near.plot < 2, near)
    assertThrows[IllegalArgumentException](GroundLimits(crownsFrom = 3, crownsWhole = 3))
    assertThrows[IllegalArgumentException](GroundLimits(crownsWhole = 13))
  }

  private val level = Land((x, _) => 0.1 * x, cover = (_, _) => 0.9)
  private val kinds = ArraySeq(PlantKind.oak -> 1.0, PlantKind.spruce -> 1.0, PlantKind.birch -> 1.0, PlantKind.bush -> 1.0)

  private def plants(look: WoodsLook, x: Double = 1000, radius: Double = 400): ArraySeq[Plant] = {
    val found = ArraySeq.newBuilder[Plant]
    new WoodsPlan(level, look).near(x, 0, radius)(found += _)
    found.result()
  }

  private def trunks(all: ArraySeq[Plant]): Set[Pga3dPoint] = all.filter(!_.kind.isLow).map(_.place).toSet

  test("kinds follow the place by `shareAt`, no trunk moves by it, and none stands where every kind has 0") {
    val usual = plants(WoodsLook(kinds))
    val split = plants(WoodsLook(kinds, shareAt = (kind, _, z, _) => if (kind == PlantKind.spruce) (if (z > 0) 1 else 0) else if (kind == PlantKind.oak) (if (z > 0) 0 else 1) else 0))
    assert(trunks(split) == trunks(usual) && trunks(usual).size > 5000)
    assert(trunks(plants(WoodsLook(kinds.map((kind, share) => (kind, if (kind == PlantKind.oak) 7 * share else share))))) == trunks(usual))
    assert(split.forall(plant => plant.kind == (if (plant.place.z > 0) PlantKind.spruce else PlantKind.oak)))

    val cleared = plants(WoodsLook(kinds, shareAt = (_, _, z, _) => if (z > 0) 0 else 1))
    assert(trunks(cleared) == trunks(usual).filter(_.z <= 0))
  }

  test("a kind with four times the share has four times as many, and low plants are as many as `shareAt` says") {
    def count(factor: Double, kind: PlantKind): Double = plants(WoodsLook(kinds, shareAt = (of, _, _, _) => if (of == kind) factor else 1)).count(_.kind == kind).toDouble

    val (spruces, others) = plants(WoodsLook(kinds, shareAt = (kind, _, _, _) => if (kind == PlantKind.spruce) 4 else 1), radius = 900).filter(!_.kind.isLow).partition(_.kind == PlantKind.spruce)
    val ofThem = spruces.size.toDouble / (spruces.size + others.size)
    info(f"$ofThem%.2f spruces with a share of 4 among 6")
    assert(ofThem > 0.55 && ofThem < 0.78)
    val (whole, half) = (count(1, PlantKind.bush), count(0.5, PlantKind.bush))
    assert(whole > 500 && Math.abs(half / whole - 0.5) < 0.06 && count(0, PlantKind.bush) == 0, s"$whole bushes, $half")
  }

  test("`tallAt` scales a tree with its trunk and its crown, within its bounds, and who walks is pushed to the new bark") {
    val usual = plants(WoodsLook(kinds), radius = 200)
    for ((asked, times) <- ArraySeq(0.5 -> 0.5, 1.7 -> 1.7, 0.01 -> 0.25, 9.0 -> 2.0)) {
      val scaled = plants(WoodsLook(kinds, tallAt = (_, _, _, _) => asked), radius = 200)
      assert(scaled.map(_.place) == usual.map(_.place) && scaled.map(_.kind) == usual.map(_.kind))
      for ((plant, before) <- scaled.zip(usual)) {
        assert(Math.abs(plant.height / before.height / times - 1) < 1e-6 && Math.abs(plant.trunkRadius / before.trunkRadius / times - 1) < 1e-6 && Math.abs(plant.crownRadius / before.crownRadius / times - 1) < 1e-6)
      }
    }
    val thick = PlantKind.oak.copy(name = "thick", trunkRadius = 1.1)
    val plan = new WoodsPlan(level, WoodsLook(ArraySeq(thick -> 1.0), spacing = 20, tallAt = (_, _, _, _) => 2))
    var met = 0
    plan.near(1000, 0, 200) { tree =>
      met += 1
      val pushed = plan.push(Pga3dPoint(tree.place.x + 2 * 1.1 * 0.7 - 0.01, tree.place.y + 1, tree.place.z))
      assert(Math.hypot(pushed.x - tree.place.x, pushed.z - tree.place.z) > tree.trunkRadius + 0.3 - 1e-9)
    }
    assert(met > 50)
  }

  test("by default kinds with needles are more higher up, and all are as tall as they are") {
    def needles(x: Double): Double = {
      val trees = plants(WoodsLook(), x, radius = 900).filter(!_.kind.isLow)
      assert(trees.forall(tree => tree.scale >= 0.7 && tree.scale <= 1.3))
      trees.count(_.kind.hasNeedles).toDouble / trees.size
    }

    val (below, above) = (needles(0), needles(2000))
    info(f"$below%.2f of the trees have needles at 0 m, $above%.2f at 200 m")
    assert(below < 0.5 && above > below + 0.2)
  }

  test("the belts of a mountain: birches by the water, oaks below, pines where it is steep, spruces above, lower towards the top") {
    val mountain = Land((x, z) => 0.1 * x + (if (z > 2000) 0.5 * (z - 2000) else 0), water = 0, cover = (_, _) => 0.9, limits = GroundLimits(woodsTo = 400))
    val plan = new WoodsPlan(mountain, WoodsLook.belts(foot = 0, top = 400, water = 0))

    def belt(x: Double, z: Double = 0, radius: Double = 300)(isThere: Plant => Boolean): (most: String, height: Double) = {
      val found = ArraySeq.newBuilder[Plant]
      plan.near(x, z, radius)(plant => if (!plant.kind.isLow && isThere(plant)) found += plant)
      val trees = found.result()
      val (most, own) = trees.groupBy(_.kind).maxBy(_._2.size)
      assert(trees.size > 30 && own.size > 0.6 * trees.size, s"${own.size} of ${trees.size} trees are of ${most.name}")
      (most.name, own.map(_.scale).sum / own.size)
    }

    assert(belt(30)(_.place.y < 2.6).most == "birch" && belt(800)(_ => true).most == "oak")
    val (spruces, top) = (belt(2700)(_ => true), belt(3600)(_.kind == PlantKind.spruce))
    assert(spruces.most == "spruce" && top.height < 0.8 * spruces.height, s"$spruces, $top")
    assert(belt(300, z = 2130, radius = 100)(_.place.z > 2010).most == "pine")
    assertThrows[IllegalArgumentException](WoodsLook.belts(foot = 300, top = 300))
  }

  test("what the ground is told of the crowns at a place is the mean of the trees there, and nothing where none grow") {
    val look = WoodsLook(kinds, shareAt = (kind, x, _, _) => if (x > 1000) 0 else if (kind == PlantKind.birch) 1 else 0, tallAt = (_, _, z, _) => if (z > 0) 0.5 else 1)
    val plan = new WoodsPlan(level, look)
    val crowns = new Array[Double](4)
    val point = new LandPoint
    for ((z, shade) <- ArraySeq(-50.0 -> PlantKind.birch.shade, 50.0 -> 0.5 * PlantKind.birch.shade)) {
      plan.crownsAt(500, z, point, crowns)
      assert(Math.abs(crowns(0) - PlantKind.birch.leafColor.r) < 1e-12 && Math.abs(crowns(1) - PlantKind.birch.leafColor.g) < 1e-12 && Math.abs(crowns(3) - shade) < 1e-12)
    }
    plan.crownsAt(1500, 0, point, crowns)
    assert(crowns(3) == 0 && crowns(1) == plan.crowns.nn.g)
  }
}
