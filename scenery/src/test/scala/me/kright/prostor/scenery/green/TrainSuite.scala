package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{CellRange, Placement, WorldCell}
import me.kright.prostor.osm.MapSketch
import me.kright.prostor.region.site.{AlongLine, CellSite}
import me.kright.prostor.region.traffic.{RakeTrails, Traffic, TrafficNet, TrafficNetBuilder}
import me.kright.prostor.region.{GroundPoint, RegionCell, RegionHeights}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class TrainSuite extends AnyFunSuite {
  private val heights = RegionHeights.level(20, waterLevel = 17)
  private val cells = CellRange(0, 0, 1, 0, RegionCell.side)

  private def groundOf(place: Placement, along: Double): GroundPoint = {
    val at = place(Pga3dPoint(0, 0, along))
    GroundPoint(at.x, at.z)
  }

  private def wagonsOf(plan: RegionCell): ArraySeq[(shape: WagonShape, place: Placement)] = {
    val trains = new StandingTrainPlanner(new CellSite(plan)).trains
    for (shape <- ArraySeq.from(WagonShape.values); place <- trains.placesOf(shape.source)) yield (shape = shape, place = place)
  }

  test("wagons stand on side tracks and at the ends of a station, in no hall and not in each other") {
    val map = new MapSketch
    for (i <- 0 until 24) {
      map.line("railway" -> "rail", "service" -> "yard")((10, 20 + 5.0 * i), (200, 20 + 5.0 * i), (480, 40 + 5.0 * i))
      map.line("railway" -> "rail")((60, 200 + 5.0 * i), (180, 200 + 5.0 * i))
      map.line("railway" -> "rail")((180, 200 + 5.0 * i), (900, 200 + 5.0 * i))
    }
    map.box("building" -> "train_station")(40, 190, 120, 330)
    val plan = map.plans(cells)(WorldCell(0, 0, RegionCell.side))
    val wagons = wagonsOf(plan)
    for ((shape, place) <- wagons; along <- Array(-shape.bogie, shape.bogie); at = groundOf(place, along)) {
      assert(plan.rails.exists(rail => AlongLine.nearest(rail.line, at).metres < 0.1), s"$shape at $at")
      assert(at.x > 120 || at.z < 190)
    }
    val (yard, station) = wagons.partition(wagon => groundOf(wagon.place, 0).z < 180)
    assert(yard.length > 60 && station.length > 25)
    for (i <- wagons.indices; j <- 0 until i) {
      val (one, other) = (groundOf(wagons(i).place, 0), groundOf(wagons(j).place, 0))
      assert((one - other).length > (if (Math.abs(one.z - other.z) > 3) 4 else (wagons(i).shape.length + wagons(j).shape.length) / 2 - 0.1))
    }
  }

  test("a train comes to a stand where its line ends, and is taken away when nobody is near") {
    val map = new MapSketch
    map.line("railway" -> "rail")((-9 to 9).map(i => (i * 100.0, 100.0))*)
    val builder = new TrafficNetBuilder(CellRange(-1, 0, 0, 0, RegionCell.side), heights, isLeftHand = false, stopsAtEnds = true)
    builder.addLines(map.plans(CellRange(-1, 0, 0, 0, RegionCell.side)).values)
    val train = new Traffic(builder.result(), 1, onMetre = 1, front = Array(4), base = Array(13), length = Array(120), seed = 3)
    train.hiddenFrom = 700
    train.seenTo = 1500
    for (_ <- 0 until 2400) train.follow(0.05, 0, 0)
    assert(train.way(0) >= 0 && train.lives(0) == 1)
    val rest = train.net.length(train.way(0)) - train.along(0)
    assert(train.speed(0) < 0.1 && rest > 4 && rest < 10, s"$rest m before the end")
    train.follow(0.05, -1200, 0)
    assert(train.lives(0) == 2 || train.way(0) < 0)
  }

  test("trains that begin after the streets around the eye became others stand on the new tracks with all of their length") {
    def netOf(cells: CellRange, tracks: Int): TrafficNet = {
      val map = new MapSketch
      for (i <- 0 until tracks) map.line("railway" -> "rail")((0 to 20).map(k => (cells.west + k * 50.0, 100.0 + 20 * i))*)
      val builder = new TrafficNetBuilder(cells, heights, isLeftHand = false, stopsAtEnds = true)
      builder.addLines(map.plans(cells).values)
      builder.result()
    }
    val (first, other) = (netOf(CellRange(8, 0, 9, 0, RegionCell.side), tracks = 1), netOf(CellRange(-1, 0, 0, 0, RegionCell.side), tracks = 9))
    val trains = new Traffic(first, 6, onMetre = 1, front = Array.fill(6)(4), base = Array.fill(6)(13), length = Array.fill(6)(120), seed = 3)
    trains.hiddenFrom = 0
    trains.seenTo = 1500
    val trails = new RakeTrails(trains, longest = 120)
    def follow(x: Double): Unit = for (_ <- 0 until 100) {
      trains.follow(0.05, x, 100)
      trails.follow()
    }
    follow(4500)
    trains.moveTo(other)
    follow(0)
    val there = (0 until trains.count).filter(trains.way(_) >= 0)
    assert(there.length > 3)
    for (train <- there; behind <- 0 to 120 by 10) {
      val (x, z) = (trails.of(train, behind, axis = 0), trails.of(train, behind, axis = 2))
      assert(Math.abs(z - trains.z(train)) < 0.1 && Math.abs(Math.abs(x - trains.x(train)) - behind) < 0.6, s"$behind m behind ${trains.x(train)}, ${trains.z(train)}: $x, $z")
    }
  }
}
