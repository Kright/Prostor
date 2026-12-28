package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** what a wheel, a ray and a walker find on a bridge, under it and at its ends */
class BridgeSuite extends AnyFunSuite {
  private val valley = Land((x, z) => 20 - 16 * Math.exp(-x * x / 500) + 0.02 * z)
  private val overValley = valley.withRoads(Road.asphalt(Array(Pga3dPoint(-200, 0, 0), Pga3dPoint(200, 0, 0)), bridges = ArraySeq(Bridge(Pga3dPoint(-50, 0, 0), Pga3dPoint(50, 0, 0)))))
  private val eight = Array(Pga3dPoint(0, 8, -200), Pga3dPoint(0, 8, 0), Pga3dPoint(0, 8, 200), Pga3dPoint(-150, 4, 250), Pga3dPoint(-250, 0, 120), Pga3dPoint(-120, 0, 0),
    Pga3dPoint(0, 0, 0), Pga3dPoint(120, 0, 0), Pga3dPoint(250, 0, -120), Pga3dPoint(150, 4, -250))
  /** a track that goes over itself at zero */
  private val overItself = Land((_, _) => 0).withRoads(Road.asphalt(eight, width = 10, autoHeight = false, isClosed = true, tilt = RoadTilt.forSpeed(20), bridges = ArraySeq(Bridge(Pga3dPoint(0, 0, -45), Pga3dPoint(0, 0, 45)))))

  private def steps(from: Double, to: Double, count: Int): IndexedSeq[Double] = (0 to count).map(i => from + (to - from) * i / count)

  test("a wheel rolls over a bridge from end to end without a step, whoever is below stays below") {
    for ((land, number) <- Seq(overValley -> 0, overItself -> 0); line = land.roadLines(number); on = land.bridges(0); aside <- Seq(-4.0, 0.0, 4.0)) {
      val start = on.from - 30
      var before = Double.NaN
      for (metres <- steps(0, on.length + 60, 2000)) {
        val at = line.place((start + metres + line.length) % line.length, aside).pose.origin
        val floor = land.floor(at.x, at.y + 0.3, at.z)
        assert(Math.abs(floor - at.y) < 0.01, s"$metres m from the start, $aside aside: $floor, not ${at.y}")
        assert(before.isNaN || Math.abs(floor - before) < 0.02)
        before = floor
      }
    }
    assert(overValley.floor(0, 6, 0) == valley.height(0, 0) && overValley.height(0, 0) == valley.height(0, 0))
    assert(Math.abs(overItself.floor(0, 0.4, 0) - 0.06) < 0.01 && Math.abs(overItself.floor(0, 8.4, 0) - 8.06) < 0.05)
  }

  test("nothing of the ground is as high as the deck, before it, beside it or under it, and no step is in it") {
    for (land <- Seq(overValley, overItself); on = land.bridges(0); line = on.line; aside <- steps(-on.halfWidth, on.halfWidth, 12)) {
      for (metres <- steps(0.75, on.length - 0.75, 800); at = line.place(on.from + metres, aside).pose.origin)
        assert(land.height(at.x, at.z) < at.y - 0.25, s"$metres m from the end, $aside aside")
    }
    for (land <- Seq(overValley, overItself); x <- steps(-70, 70, 90); z <- steps(-70, 70, 90)) {
      def slope(dx: Double, dz: Double): Double = Math.abs(land.height(x + dx, z + dz) - land.height(x, z)) / 0.5

      // 0.3 m at the joint
      assert(Math.max(slope(0.5, 0), slope(0, 0.5)) < 2.0, s"at $x, $z")
    }
  }

  test("over a deep valley of an island, in a bend and across a slope, the ground at both ends has no step and stays under the deck") {
    val (from, to) = (Pga3dPoint(-262, 0, -1294), Pga3dPoint(-202, 0, -1171))
    val way = (to - from).normalizedByNorm
    val bend = Pga3dVector(way.z, 0, -way.x)
    val island = Land(Lands.island(half = 2500, high = 480, seed = 7), water = 0)
      .withRoads(Road.asphalt(Array(from - way * 220 + bend * 60, from - way * 60, to + way * 60, to + way * 220 + bend * 90), tilt = RoadTilt.forSpeed(18), bridges = ArraySeq(Bridge(from, to))))
    val on = island.bridges(0)
    for (end <- Seq(from, to); x <- steps(-45, 45, 180); z <- steps(-45, 45, 180)) {
      val height = island.height(end.x + x, end.z + z)
      val step = Math.max(Math.abs(island.height(end.x + x + 0.01, end.z + z) - height), Math.abs(island.height(end.x + x, end.z + z + 0.01) - height))
      assert(step < 0.12, s"at $x, $z from $end")
    }
    for (metres <- steps(0.75, on.length - 0.75, 300); aside <- steps(-on.halfWidth, on.halfWidth, 8); at = on.line.place(on.from + metres, aside).pose.origin)
      assert(island.height(at.x, at.z) < at.y - 0.25)
  }

  test("a road below a bridge of its own road or of another one stays a road, as high as it was") {
    val point = new LandPoint
    val line = overItself.roadLines(0)
    for (x <- steps(-30, 30, 60)) {
      val road = line.place(line.metresTo(line.nearest(Pga3dPoint(x, 0, 0))), aside = 0.1 * x).pose.origin
      overItself.at(road.x, road.z, point)
      assert(road.y < 0.5 && point.kind == GroundKind.Asphalt && Math.abs(point.height - road.y) < 1e-3)
      overItself.floorAt(x, 0.3, 3, point)
      assert(point.kind == GroundKind.Asphalt && point.normalY > 0.99)
    }
    overItself.at(0, 20, point)
    assert(point.kind != GroundKind.Asphalt && point.cover == 0)
  }

  test("the normal of a floor is that of a leaning, climbing deck") {
    val leaning = Land((x, _) => if (Math.abs(x) < 40) -10 else 0).withRoads(Road.asphalt(Array(Pga3dPoint(-100, 0, 0), Pga3dPoint(100, 10, 30)), autoHeight = false, tilt = RoadTilt.ofPoints(0.2, 0.2),
      bridges = ArraySeq(Bridge(Pga3dPoint(-60, 0, 0), Pga3dPoint(60, 0, 20)))))
    val line = leaning.roadLines(0)
    val point = new LandPoint
    for (along <- steps(50, 150, 20); aside <- Seq(-3.0, 0.0, 3.0)) {
      val place = line.place(along, aside).pose
      val at = place.origin
      leaning.floorAt(at.x, at.y + 0.2, at.z, point)
      assert((point.normal - place.axisY).norm < 0.03 && Math.abs(point.height - at.y) < 0.001 && point.fromRoad < 0)
    }
  }

  test("a ray meets the deck from above, from below and from aside, and passes under it") {
    val down = Pga3dVector(0, -1, 0)
    val top = overValley.floor(3, 25, 1)
    assert(Math.abs(overValley.hit(Pga3dPoint(3, top + 5, 1), down, within = 50) - 5) < 0.002)
    assert(Math.abs(overValley.hit(Pga3dPoint(3, top - 5, 1), Pga3dVector(0, 1, 0), within = 50) - 4.2) < 0.002)
    val fromAside = overValley.hit(Pga3dPoint(3, top - 0.4, -30), Pga3dVector(0, 0, 1), within = 50)
    assert(Math.abs(fromAside - (30 - overValley.bridges(0).halfWidth)) < 0.01)
    assert(overValley.hit(Pga3dPoint(3, top - 3, -30), Pga3dVector(0, 0, 1), within = 60).isInfinite)
    assert(overValley.hit(Pga3dPoint(3, top + 2, -30), Pga3dVector(0, 0, 1), within = 60).isInfinite)
    val random = new scala.util.Random(5)
    for (_ <- 0 until 3000) {
      val from = Pga3dPoint(60 * random.nextGaussian(), 12 + 6 * random.nextGaussian(), 60 * random.nextGaussian())
      val way = Pga3dVector(random.nextGaussian(), 0.4 * random.nextGaussian(), random.nextGaussian()).normalizedByNorm
      val far = overItself.hit(from, way, within = 200)
      if (from.y > 9 && far < 200) {
        val at = from + way * far
        // either on a floor or at a side or underside
        val floor = overItself.floor(at.x, at.y, at.z)
        val isOnFloor = Math.abs(floor - at.y) < 0.03 + 0.005 * far
        val above = overItself.floor(at.x + 0.05 * way.x, at.y + 0.5, at.z + 0.05 * way.z)
        assert(isOnFloor || above - at.y < 0.9 && above > at.y, s"$from $way: $far")
      }
    }
  }

  test("piers stand on the land under the deck, evenly, and on no road below") {
    val piers = overValley.bridges(0).piers
    assert(piers.size == 4)
    for (pier <- piers) assert(pier.foot.y == overValley.height(pier.foot.x, pier.foot.z) && Math.abs(pier.foot.y + pier.height + 0.8 - overValley.floor(pier.foot.x, 25, pier.foot.z)) < 1e-9)
    val overRoad = overItself.bridges(0).piers
    assert(overRoad.nonEmpty && overRoad.forall(pier => Math.abs(pier.foot.z) > 5 + pier.radius + 1))
    val later = overValley.withRoads(Road.dirt(Array(Pga3dPoint(-10, 0, -100), Pga3dPoint(-10, 0, 100))))
    assert(later.bridges(0).piers.forall(pier => Math.abs(pier.foot.x + 10) > 2.2 + pier.radius + 1) && later.bridges(0).piers.size == 4)
  }

  test("rails keep who is on a deck, piers who is below, and nobody else is moved") {
    val on = overValley.bridges(0)
    val top = overValley.floor(5, 25, 0)
    for (y <- Seq(top, top + 1.7); aside <- Seq(-4.1, -3.0, 0.0, 3.0, 4.1); radius <- Seq(0.3, 1.0)) {
      val at = overValley.push(Pga3dPoint(5, y, aside), radius)
      assert(Math.abs(at.z) <= on.railAt - radius + 1e-9 && at.x == 5 && at.y == y)
    }
    val inside = Pga3dPoint(5, top + 1, 1)
    assert(overValley.push(inside, 0.3) eq inside)
    val below = Pga3dPoint(5, top - 3, 4.1)
    assert(overValley.push(below, 0.3) eq below)
    val flying = Pga3dPoint(5, top + 4, 4.1)
    assert(overValley.push(flying, 0.3) eq flying)
    val pier = on.piers(1)
    val out = overValley.push(pier.foot + Pga3dVector(0.1, 1.5, 0), 0.4)
    assert(Math.abs(Math.hypot(out.x - pier.foot.x, out.z - pier.foot.z) - 0.4 - pier.radius) < 1e-9)
  }

  test("a bridge over the beginning of a closed road is one like the others") {
    val turned = eight.drop(1) ++ eight.take(1)
    val land = Land((_, _) => 0).withRoads(Road.asphalt(turned, width = 10, autoHeight = false, isClosed = true, tilt = RoadTilt.forSpeed(20), bridges = ArraySeq(Bridge(Pga3dPoint(0, 0, 45), Pga3dPoint(0, 0, -45)))))
    val on = land.bridges(0)
    assert(on.to < on.from && Math.abs(on.length - 90) < 3)
    for (z <- steps(-60, 60, 240)) assert(Math.abs(land.floor(0, 9, z) - overItself.floor(0, 9, z)) < 0.05, s"at $z")
    for (z <- steps(-60, 60, 240)) assert(Math.abs(land.height(1, z) - overItself.height(1, z)) < 0.1, s"at $z")
    assert(on.piers.size == overItself.bridges(0).piers.size)
  }

  test("a bridge up to the last point of an open road, and one over land that comes up to it") {
    val pier = Land((x, _) => if (x > 60) -8 else 0).withRoads(Road.path(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(100, 0, 0)), bridges = ArraySeq(Bridge(Pga3dPoint(55, 0, 0), Pga3dPoint(100, 0, 0)))))
    assert(pier.bridges(0).to == pier.roadLines(0).length)
    val hump = Land((x, _) => 6 * Math.exp(-x * x / 200) - 4).withRoads(Road.asphalt(Array(Pga3dPoint(-100, 0, 0), Pga3dPoint(100, 0, 0)), autoHeight = false, bridges = ArraySeq(Bridge(Pga3dPoint(-40, 0, 0), Pga3dPoint(40, 0, 0)))))
    for (x <- steps(-39, 39, 200); z <- Seq(-4.0, 0.0, 4.0)) assert(hump.height(x, z) < hump.floor(x, 0.4, z) - 0.25 && Math.abs(hump.floor(x, 0.4, z)) < 0.1)
  }

  test("a road that wants bridges is told where") {
    val road = Road.asphalt(Array(Pga3dPoint(-200, 22, 0), Pga3dPoint(200, 22, 0)), autoHeight = false)
    val found = Bridge.over(valley, road)
    assert(found.size == 1 && Math.abs(found(0).from.x + found(0).to.x) < 2 && found(0).to.x > 25 && found(0).to.x < 60)
    assert(Bridge.over(Land((_, _) => 0), Road.dirt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(100, 0, 0)))).isEmpty)
    val ring = overItself.roadLines(0).road.copy(bridges = ArraySeq.empty)
    assert(Bridge.over(Land((_, _) => 0), ring).size == 1)
    assert(valley.withRoads(road.copy(bridges = found)).bridges(0).length > 50)
  }

  test("what cannot be a bridge is refused with the reason") {
    def refusal(make: => Any): String = intercept[IllegalArgumentException](make).getMessage

    val points = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(100, 0, 0))
    assert(refusal(Bridge(points(0), points(0))).contains("to the same place"))
    assert(refusal(Bridge(points(0), points(1), deck = 0)).contains("a deck of 0.0 m"))
    assert(refusal(valley.withRoads(Road.dirt(points, bridges = ArraySeq(Bridge(Pga3dPoint(-20, 0, 0), Pga3dPoint(-30, 0, 5)))))).contains("begins and ends at one place"))
    assert(refusal(valley.withRoads(Road.dirt(points, bridges = ArraySeq(Bridge(Pga3dPoint(10, 0, 0), Pga3dPoint(50, 0, 0)), Bridge(Pga3dPoint(40, 0, 0), Pga3dPoint(80, 0, 0)))))).contains("two bridges of one road"))
  }
}
