package me.kright.prostor.region.traffic

import me.kright.prostor.model.CellRange
import me.kright.prostor.region.ListedCells.*
import me.kright.prostor.region.*
import me.kright.prostor.region.site.AlongLine
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class TrafficSuite extends AnyFunSuite {
  private val net = TrafficTown.streets()
  private val streets = TrafficTown.plans.flatMap(_.streets).filter(_.kind.isForCars)

  private def passed(traffic: Traffic, seconds: Int)(each: => Unit): Unit =
    for (_ <- 0 until seconds * 10) {
      traffic.follow(0.1, 0, 0)
      each
    }

  private def driving(traffic: Traffic): ArraySeq[Int] = ArraySeq.range(0, traffic.count).filter(traffic.way(_) >= 0)

  test("cars stay on their streets for ten minutes, but for the inner corner of a turn") {
    val traffic = TrafficTown.cars(net, 150)
    var turn = 0
    passed(traffic, 600) {
      turn += 1
      if (turn % 20 == 0) for (car <- driving(traffic); (x, z) <- Array((traffic.x(car), traffic.z(car)), (traffic.rearX(car), traffic.rearZ(car)))) {
        val aside = streets.map(street => AlongLine.nearest(street.line, GroundPoint(x, z)).metres - street.width / 2).min
        assert(aside < (if (net.isTurn(traffic.way(car)) || traffic.along(car) < 5) 0.8 else 0), s"$aside m beside the street at $x $z")
      }
    }
  }

  test("nobody drives where another one is, but for a touch at a crossing now and then") {
    val traffic = TrafficTown.cars(net, 150)
    var (met, looked) = (0, 0)
    passed(traffic, 300) {
      val cars = driving(traffic)
      looked += cars.length
      for (i <- cars.indices; j <- 0 until i) {
        val (a, b) = (cars(i), cars(j))
        val x = (traffic.x(a) + traffic.rearX(a) - traffic.x(b) - traffic.rearX(b)) / 2
        val z = (traffic.z(a) + traffic.rearZ(a) - traffic.z(b) - traffic.rearZ(b)) / 2
        if (x * x + z * z < 1.6 * 1.6) met += 1
      }
    }
    assert(met < looked * 0.001, s"$met of $looked")
  }

  test("after ten minutes the town is not jammed") {
    val traffic = TrafficTown.cars(net, 150)
    passed(traffic, 600)(())
    var (metres, cars) = (0.0, 0)
    passed(traffic, 60) {
      for (car <- driving(traffic)) metres += traffic.speed(car) * 0.1
      cars = Math.max(cars, driving(traffic).length)
    }
    assert(cars > 120)
    assert(metres / 60 / cars > 3, "m/s of a car on the average")
  }

  test("those who come against each other have the other on their left, and on their right where that is the rule") {
    for (street <- streets if !street.isOneWay) {
      val (right, left) = (StreetLanes.of(street, isLeftHand = false), StreetLanes.of(street, isLeftHand = true))
      assert(right.forward.min - right.backward.max > 1.8)
      assert(left.backward.min - left.forward.max > 1.8)
    }
  }

  test("a car drives in the lane of its way") {
    for (isLeftHand <- ArraySeq(false, true)) {
      val traffic = TrafficTown.cars(TrafficTown.streets(isLeftHand), 100)
      passed(traffic, 20)(())
      for (car <- driving(traffic); way = traffic.way(car) if !traffic.net.isTurn(way) && traffic.along(car) > 12 && traffic.along(car) < traffic.net.length(way) - 12) {
        val at = GroundPoint(traffic.x(car), traffic.z(car))
        val street = streets.minBy(street => AlongLine.nearest(street.line, at).metres)
        val near = AlongLine.nearest(street.line, at)
        val right = (at.x - near.at.x) * near.way.right.x + (at.z - near.at.z) * near.way.right.z
        val isForward = (traffic.x(car) - traffic.rearX(car)) * near.way.x + (traffic.z(car) - traffic.rearZ(car)) * near.way.z > 0
        val lanes = StreetLanes.of(street, isLeftHand)
        assert((if (isForward) lanes.forward else lanes.backward).exists(lane => Math.abs(lane - right) < 0.4), s"$right for ${lanes.forward.toVector} ${lanes.backward.toVector} at $at, ${street.kind} ${street.width}")
      }
    }
  }

  test("on a net of other streets those go on who drive on what both have") {
    val some = new TrafficNetBuilder(CellRange(-1, -1, 0, 0, RegionCell.side), TrafficTown.heights, isLeftHand = false)
    TrafficTown.plans.filter(_.square.ix < 1).foreach(some.add)
    val traffic = TrafficTown.cars(net, 150)
    passed(traffic, 30)(())
    val before = (traffic.x.clone, traffic.z.clone)
    val west = driving(traffic).filter(car => traffic.x(car) < -20)
    traffic.moveTo(some.result())
    assert(west.count(traffic.way(_) >= 0) > 0.9 * west.length)
    traffic.follow(0.05, 0, 0)
    for (car <- west if traffic.way(car) >= 0 && traffic.lives(car) == 1) assert(Math.abs(traffic.x(car) - before._1(car)) + Math.abs(traffic.z(car) - before._2(car)) < 1.5)
    passed(traffic, 60)(())
    assert(driving(traffic).count(traffic.speed(_) > 1) > 60)
  }

  test("the same seed drives the same way") {
    val (one, other) = (TrafficTown.cars(net, 80), TrafficTown.cars(net, 80))
    passed(one, 60)(())
    passed(other, 60)(())
    assert(one.x.sameElements(other.x) && one.z.sameElements(other.z))
  }

  test("trams go against each other on two tracks, each on its right") {
    val tracks = TrafficTown.tracks
    val lanes = (0 until tracks.ways).filter(way => !tracks.isTurn(way) && tracks.length(way) > 20)
    assert(lanes.nonEmpty)
    for (way <- lanes) {
      val isToEast = tracks.x(tracks.first(way + 1) - 1) > tracks.x(tracks.first(way))
      assert(isToEast == tracks.z(tracks.first(way)) > 30)
    }
  }

  test("two trams on one track keep far apart, also after minutes") {
    val trams = new Traffic(TrafficTown.tracks, 12, onMetre = 1, front = Array.fill(12)(1.8), base = Array.fill(12)(6.2), length = Array.fill(12)(29.4), seed = 5, apart = 200)
    trams.hiddenFrom = 250
    trams.seenTo = 480
    var (near, looked) = (0, 0)
    passed(trams, 600) {
      val there = driving(trams)
      for (i <- there.indices; j <- 0 until i) {
        val (a, b) = (there(i), there(j))
        val isSameWay = (trams.x(a) - trams.rearX(a)) * (trams.x(b) - trams.rearX(b)) > 0
        if (isSameWay) {
          looked += 1
          if (Math.hypot(trams.x(a) - trams.x(b), trams.z(a) - trams.z(b)) < 100) near += 1
        }
      }
    }
    assert(looked > 3000)
    assert(near < 0.01 * looked, s"$near of $looked")
  }

  test("people walk on pavements, and on a carriageway only to get over it") {
    val paths = TrafficTown.paths
    val walkers = new Traffic(paths, 200, onMetre = 1, front = Array.fill(200)(0.25), base = Array.fill(200)(0.45), length = Array.fill(200)(0.5), seed = 5)
    passed(walkers, 300)(())
    val there = driving(walkers)
    assert(there.length > 150)
    assert(there.count(walkers.speed(_) > 0.8) > 0.8 * there.length)
    val onRoad = there.filter { i =>
      val at = GroundPoint(walkers.x(i), walkers.z(i))
      streets.exists(street => AlongLine.nearest(street.line, at).metres < street.width / 2)
    }
    assert(onRoad.forall(i => paths.isTurn(walkers.way(i))))
    assert(onRoad.length < 0.3 * there.length)
  }

  test("people go over a main street at its crossings alone, and about on a square") {
    val plan = cell(
      streets = Street.of(line((20, 250), (480, 250)), StreetKind.Primary, width = 14).copy(lanes = 4) +: ArraySeq(150.0, 350.0).map(x => Street.of(line((x, 150), (x, 350)), StreetKind.Footway)),
      areas = ArraySeq(RegionArea.of(GroundShape.rectangle(200, 380, 300, 480), AreaKind.Square)),
      spots = ArraySeq(RegionSpot.of(GroundPoint(150, 250), SpotKind.Crossing).copy(crossing = CrossingPaint.Zebra)))
    val builder = new TrafficNetBuilder(CellRange(0, 0, 0, 0, RegionCell.side), plan.heights, isLeftHand = false, isOnFoot = true)
    builder.addPaths(plan)
    val net = builder.result()
    val over = (0 until net.x.length - 1).filter(i => (net.z(i) - 250) * (net.z(i + 1) - 250) < 0 && !net.first.contains(i + 1)).map(net.x(_))
    assert(over.exists(x => Math.abs(x - 150) < 12))
    assert(!over.exists(_ > 170), over)
    assert((0 until net.x.length).count(i => net.x(i) > 210 && net.x(i) < 290 && net.z(i) > 390 && net.z(i) < 470) > 20)
  }

  test("a net without streets has no cars and is no trouble") {
    val traffic = TrafficTown.cars(TrafficNet.empty, 5)
    traffic.follow(0.1, 0, 0)
    assert(traffic.way.forall(_ == -1))
  }
}
