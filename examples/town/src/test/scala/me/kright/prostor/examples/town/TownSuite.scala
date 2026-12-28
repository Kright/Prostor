package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.Pga3dPoint
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

class TownSuite extends AnyFunSuite {
  private val plan = Town.plan

  /** each metre of a street, by its middle and the way across it */
  private def along(street: TownStreet): ArraySeq[(middle: Pga3dPoint, toSide: Double => Pga3dPoint)] =
    for ((from, to) <- street.path.zip(street.path.tail); way = to - from; across = Outline.outwards(way.normalizedByNorm); i <- 0 to way.norm.toInt) yield {
      val middle = from + way * (i / way.norm)
      (middle = middle, toSide = (metres: Double) => middle + across * metres)
    }

  test("no house stands on a road or on a pavement, and none in another one") {
    for (street <- plan.streets; place <- along(street); half = street.kind.width / 2 - 0.01; aside <- Seq(-half, -half / 2, 0.0, half / 2, half)) {
      val point = place.toSide(aside)
      val isInner = street.kind != StreetKind.Edge && (street.path ne plan.ring.path)
      if (isInner || aside == 0) assert(plan.fronts.forall(_.distance(point.x, point.z) > 0), s"$point")
    }
    for (i <- plan.fronts.indices; k <- plan.fronts.indices if i != k; corner <- plan.fronts(i).corners) assert(plan.fronts(k).distance(corner.x, corner.z) > 1)
  }

  test("a car comes from the square to each metre of each street, with half a metre at its sides") {
    val radius = 0.87 + 0.5
    val seen = mutable.HashSet((0, 0))
    val queue = mutable.Queue((0, 0))
    while (queue.nonEmpty) {
      val (x, z) = queue.dequeue()
      for ((dx, dz) <- Seq((1, 0), (-1, 0), (0, 1), (0, -1)); next = (x + dx, z + dz) if !seen(next)) {
        val ball = Pga3dPoint(next._1, 0.5, next._2)
        if (plan.edge.distance(ball.x, ball.z) < 0 && Town.obstacles.forall(_.wayOut(ball, radius).normSquare == 0)) {
          seen += next
          queue += next
        }
      }
    }
    for (street <- plan.streets if street.kind != StreetKind.Edge; place <- along(street)) {
      val cell = (Math.round(place.middle.x).toInt, Math.round(place.middle.z).toInt)
      assert(seen(cell), s"$cell of $street")
    }
  }

  test("nothing that stands or shines in the town is within a house") {
    val things = Town.furnishing
    for (place <- things.lanterns ++ things.trees ++ things.cafes ++ things.benches ++ things.tubs ++ things.tables ++ things.bicycles ++ Town.floodlights; at = place.pose.origin)
      assert(plan.fronts.forall(_.distance(at.x, at.z) > 0), s"$at")
  }

  test("a kerb is as high as the pavement is, and roads and the square are level") {
    for (street <- plan.streets if street.kind.road > 0; place <- along(street)) assert(plan.height(place.middle.x, place.middle.z) == 0)
    for (kerb <- plan.kerbs; i <- 0 until kerb.size; middle = kerb.corner(i) + (kerb.corner(i + 1) - kerb.corner(i)) * 0.5; inside = middle - kerb.outwards(i) * 0.3)
      assert(Math.abs(plan.height(inside.x, inside.z) - TownPlan.kerb) < 1e-9)
  }

  test("the square is of setts, a pavement of slabs, the ring of asphalt, and behind it is grass") {
    val seen = for (x <- -200 to 200 by 2; z <- -200 to 200 by 2) yield (surface = Town.ground.surface(x, z), x = x, z = z)
    assert(Town.ground.surface(0, 0) == RoadSurface.Setts)
    assert(RoadSurface.values.forall(kind => seen.exists(_.surface == kind)))
    assert(seen.forall(it => (it.surface == RoadSurface.Grass) == (plan.edge.distance(it.x, it.z) > TownGround.walk)))
    assert(seen.filter(_.surface == RoadSurface.Asphalt).forall(it => Math.abs(plan.edge.distance(it.x, it.z)) < plan.ring.kind.road && plan.height(it.x, it.z) == 0))
  }

  test("houses of a block stand wall to wall around it, each shop with a name of its own beside its neighbours") {
    for ((block, front) <- Town.houses.zip(plan.fronts)) {
      val metres = block.flatMap(_.fronts).map(_.length).sum
      val around = ArraySeq.tabulate(front.size)(i => (front.corner(i + 1) - front.corner(i)).norm).sum
      assert(Math.abs(metres - around) < 0.15 * around)
      for ((one, next) <- block.zip(block.tail)) assert(one.shop != next.shop)
    }
  }

  test("flags hang from house to house, and under them is a street") {
    val strings = Town.furnishing.flags
    assert(strings.size > 4)
    for (string <- strings; share <- 0 to 10) {
      val place = string.from + (string.to - string.from) * (share / 10.0)
      val away = plan.fronts.map(_.distance(place.x, place.z)).min
      if (share % 10 == 0) assert(Math.abs(away) < 0.01, s"$place") else assert(away > 0, s"$place")
    }
  }

  test("the number of a room tells the trade of its shop, and each trade is in the town") {
    for (trade <- Trade.values; shop <- Seq(Int.MinValue, -1, 0, 77, Int.MaxValue); room = trade.room(shop)) assert(room >= 0 && room < 256 && room / Trade.shops == trade.ordinal)
    val inTown = Town.houses.flatten.map(_.trade).toSet
    assert(Trade.values.forall(inTown))
  }

  test("no window has light by day; half of the rooms have at dusk, fewer each hour until few are left at two in the night") {
    val (noon, moon) = (90000.0, 0.2)
    assert(TownLights.windows(12, noon).lit == 0 && TownLights.windows(12, noon).shops == 0)
    assert(TownLights.windows(8, noon).lit == 0)
    val night = Seq(20.5, 21.5, 22.5, 23.5, 0.5, 1.5).map(TownLights.windows(_, moon).lit)
    assert(night.head > 0.45f && night.last < 0.12f)
    for ((sooner, later) <- night.zip(night.tail)) assert(later <= sooner)
    assert(TownLights.windows(6, moon).lit > night.last, "those who get up")
    assert(TownLights.windows(21, moon) == TownLights.windows(21, moon))
  }
}
