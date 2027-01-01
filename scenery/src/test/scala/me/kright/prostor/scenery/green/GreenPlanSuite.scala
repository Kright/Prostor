package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{CellRange, Placement, WorldCell}
import me.kright.prostor.osm.{InventedTowns, MapSketch}
import me.kright.prostor.region.site.{AlongLine, CellSite}
import me.kright.prostor.region.{BridgeDecks, GroundPoint, RegionCell}
import me.kright.prostor.scenery.{CellDetail, GreenLayer}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class GreenPlanSuite extends AnyFunSuite {
  private val towns = ArraySeq(InventedTowns.town(1), InventedTowns.town(7), InventedTowns.junctions).map(_.plans(CellRange(-1, -1, 1, 1, RegionCell.side)))
  private val made = for (town <- towns; cell <- town.values; plan = cell.copy(decks = BridgeDecks.none)) yield plan -> new GreenPlan(plan, isLeftHand = false)

  /** metres to the side of the nearest that is in the way, below 0 within it */
  private def toRoad(plan: RegionCell, place: GroundPoint): Double =
    plan.streets.filter(street => street.kind.isForCars && !street.isTunnel).map(street => AlongLine.nearest(street.line, place).metres - street.width / 2).minOption.getOrElse(Double.PositiveInfinity)

  private def isInHouse(plan: RegionCell, place: GroundPoint): Boolean = plan.buildings.exists(_.shape.contains(place.x, place.z))

  private def isInWater(plan: RegionCell, place: GroundPoint): Boolean = plan.waters.exists(_.shape.contains(place.x, place.z))

  private def placesOf(standings: Standings): ArraySeq[GroundPoint] =
    for (thing <- standings.things; i <- 0 until thing.places.size) yield {
      val at = thing.places(i)(Pga3dPoint(0, 0, 0))
      GroundPoint(at.x, at.z)
    }

  test("no tree and no bush grows in a house, on a carriageway or in water") {
    assert(made.map(_._2.trees.length).sum > 1000)
    for ((plan, green) <- made; tree <- green.trees) {
      assert(!isInHouse(plan, tree.place), s"$tree in a house")
      assert(!isInWater(plan, tree.place), s"$tree in water")
      assert(toRoad(plan, tree.place) > 0, s"$tree on a street")
    }
  }

  test("no lamp, bench or sign stands in a house, on a carriageway or in water") {
    val all = for ((plan, green) <- made; place <- placesOf(green.streets.large) ++ placesOf(green.streets.small)) yield {
      assert(!isInWater(plan, place) && toRoad(plan, place) > -0.05, s"$place")
      isInHouse(plan, place)
    }
    assert(all.length > 900)
    assert(!all.contains(true))
  }

  test("a bridge for feet has its lamps on the deck, those of the map too, and a fountain its jets") {
    val map = new MapSketch
    map.box("natural" -> "water", "water" -> "river")(200, -50, 300, 550)
    map.line("highway" -> "pedestrian", "bridge" -> "yes", "layer" -> "1", "width" -> "12")((150, 250), (350, 250))
    map.line("highway" -> "pedestrian", "width" -> "12")((50, 250), (150, 250))
    map.line("highway" -> "pedestrian", "width" -> "12")((350, 250), (450, 250))
    map.spot(250, 246, "highway" -> "street_lamp")
    map.box("natural" -> "water", "amenity" -> "fountain")(60, 60, 76, 76)
    val plan = map.plan
    val large = new GreenPlan(plan, isLeftHand = false).streets.large
    val lamps = large.placesOf(StreetThing.Lantern.source).map(_(Pga3dPoint(0, 0, 0)))
    val over = lamps.filter(at => at.x > 205 && at.x < 295)
    assert(over.length >= 6 && over.exists(at => Math.abs(at.x - 250) < 0.1 && Math.abs(at.z - 246) < 0.1))
    assert(over.forall(at => Math.abs(at.z - 250) < 6.1 && at.y > plan.heights.water(at.x, at.z) + 0.5))
    assert(large.placesOf(StreetThing.Jets.source).size == 1)
  }

  test("a lamp that the map has in a lane of a bridge stands at the nearer side of them that is free, and is away where none is") {
    def lampsOf(more: MapSketch => Unit): ArraySeq[Double] = {
      val map = new MapSketch
      map.box("natural" -> "water", "water" -> "river")(200, -50, 300, 550)
      bridge(map, 250)
      map.spot(250, 252, "highway" -> "street_lamp")
      more(map)
      val lamps = new GreenPlan(map.plan, isLeftHand = false).streets.large.placesOf(StreetThing.Lantern.source).map(_(Pga3dPoint(0, 0, 0)))
      lamps.filter(at => at.x == 250).map(_.z)
    }
    def bridge(map: MapSketch, z: Double): Unit = map.line("highway" -> "service", "bridge" -> "yes", "layer" -> "1", "width" -> "7")((150, z), (350, z))
    def track(map: MapSketch, z: Double): Unit = map.line("railway" -> "tram", "bridge" -> "yes", "layer" -> "1")((150, z), (350, z))
    def isAt(lamps: ArraySeq[Double], z: Double): Boolean = lamps.length == 1 && Math.abs(lamps.head - z) < 0.01
    assert(isAt(lampsOf(_ => ()), 253.7) && isAt(lampsOf(bridge(_, 255)), 246.3) && isAt(lampsOf(track(_, 254)), 246.3))
    assert(lampsOf { map => track(map, 254); track(map, 246) }.isEmpty)
  }

  test("no car stands in another one, where a parking lies over the strip at a kerb and streets meet at a slant") {
    val map = new MapSketch
    map.line("highway" -> "residential", "width" -> "14", "parking:both" -> "perpendicular")((-400, 60), (100, 75), (400, 60))
    map.line("highway" -> "residential", "width" -> "12", "parking:both" -> "parallel")((-400, 90), (0, 80), (400, 100))
    map.box("amenity" -> "parking")(-200, 62, 200, 92)
    val cars = new StandingCarPlanner(new CellSite(map.plans(CellRange(0, 0, 0, 0, RegionCell.side))(WorldCell(0, 0, RegionCell.side))), isLeftHand = false).cars
    val stands = for (shape <- CarShape.standing; place <- cars.placesOf(shape.source)) yield (half = shape.length / 2, place = place)
    assert(stands.length > 60)
    def told(one: (half: Double, place: Placement)): String = s"${2 * one.half} m at ${one.place.pose.origin} towards ${one.place.pose.axisZ}"
    for (i <- stands.indices; j <- 0 until i) {
      def isIn(one: (half: Double, place: Placement), other: (half: Double, place: Placement)): Boolean =
        (-4 to 4).exists { k =>
          val to = one.place(Pga3dPoint(0, 0, k * one.half / 4)) - other.place.pose.origin
          Math.abs(to.antiDotI(other.place.pose.axisX)) < 0.9 && Math.abs(to.antiDotI(other.place.pose.axisZ)) < other.half
        }
      assert(!isIn(stands(i), stands(j)) && !isIn(stands(j), stands(i)), s"${told(stands(i))} and ${told(stands(j))}")
    }
  }

  test("no tree that is a guess has its leaves in a lamp") {
    var count = 0
    for ((_, green) <- made; tree <- green.trees if !tree.isTold && !tree.tree.isBush) {
      assert(green.streets.toLamp(tree.place) > tree.crownRadius + 2.5, s"$tree")
      if (green.streets.toLamp(tree.place) < tree.crownRadius + 2.7) count += 1
    }
    assert(count > 5, "were cut back")
  }

  test("a motorway has a free verge, and a street beside it has its trees") {
    def nearest(kind: String): Double = {
      val map = new MapSketch
      map.line("highway" -> kind, "name" -> "a", "lanes" -> "2")((-600, 10), (600, 10))
      map.box("landuse" -> "grass")(-700, -300, 700, 300)
      val trees = for (plan <- map.plans(CellRange(-1, -1, 0, 0, RegionCell.side)).values; tree <- new GreenPlan(plan, isLeftHand = false).trees) yield Math.abs(tree.place.z - 10)
      assert(trees.size > 100)
      trees.min
    }
    assert(nearest("motorway") > 13)
    assert(nearest("primary") < 8)
  }

  test("a building site has growth at its edges, railway land in groups off the tracks") {
    val map = new MapSketch
    map.box("landuse" -> "construction")(20, 20, 220, 220)
    map.box("landuse" -> "railway")(20, 260, 480, 480)
    map.line("railway" -> "rail")((0, 370), (500, 370))
    val plan = map.plans(CellRange(0, 0, 0, 0, RegionCell.side))(WorldCell(0, 0, RegionCell.side))
    val trees = new GreenPlan(plan, isLeftHand = false).trees.map(_.place)
    val site = trees.filter(at => at.x > 20 && at.x < 220 && at.z > 20 && at.z < 220)
    val (inside, edge) = site.partition(at => at.x > 40 && at.x < 200 && at.z > 40 && at.z < 200)
    assert(edge.length > 2 * inside.length && inside.nonEmpty)
    val rails = trees.filter(at => at.x > 20 && at.x < 480 && at.z > 260 && at.z < 480)
    assert(rails.length > 100 && rails.forall(at => Math.abs(at.z - 370) > 3.5))
  }

  test("a car stands at the kerb of its street, in no house, and leaves room for one that drives") {
    var count = 0
    for ((plan, green) <- made) {
      val cars = placesOf(green.cars)
      for (place <- cars) {
        assert(!isInHouse(plan, place) && !isInWater(plan, place))
        val aside = toRoad(plan, place)
        assert(aside < 0 && aside > -3, s"$aside at $place")
      }
      for (i <- cars.indices; j <- 0 until i) assert((cars(i) - cars(j)).length > 1.9)
      count += cars.length
    }
    assert(count > 200)
  }

  test("all stands in the cell it was asked for") {
    for ((plan, green) <- made; place <- green.trees.map(_.place) ++ placesOf(green.cars)) assert(plan.contains(place))
  }

  test("a town made twice is the same town") {
    val layer = new GreenLayer(isLeftHand = false)
    def places(plan: RegionCell, detail: CellDetail): ArraySeq[String] =
      for (thing <- layer.things(plan, detail); i <- 0 until thing.places.size) yield thing.places(i).toString
    val again = InventedTowns.town(1).plans(CellRange(-1, -1, 1, 1, RegionCell.side))
    for ((cell, plan) <- towns(0); detail <- CellDetail.values) assert(places(plan, detail) == places(again(cell), detail))
  }
}
