package me.kright.prostor.scenery.around

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class LandSuite extends AnyFunSuite {
  private def land(kind: TownKind): LandAround = new LandAround {
    override def height(x: Double, z: Double): Double = 0
    override def fill(map: LandMap): Unit = map.fillAll((_, _) => LandUse.Town)
    override def waters(x: Double, z: Double, side: Double): ArraySeq[GroundShape] = ArraySeq.empty
    override def water(x: Double, z: Double): Double = 0
    override def town(x: Double, z: Double): TownKind = kind
    override def roadAngle(x: Double, z: Double): Double = Double.NaN
  }

  test("a sea on the border of a region without a map goes on to the horizon, straight on and round the corner, and a lake or a river does not") {
    val region = Region.of("coast", buildings = ArraySeq(Building.of(GroundShape.rectangle(100, 100, 110, 110))), waters = ArraySeq(RegionWater.of(GroundShape.rectangle(300, 0, 500, 500), WaterKind.Sea), RegionWater.of(GroundShape.rectangle(0, 200, 60, 260))),
      ground = _ => 4)
    val land = new InventedLand(region)
    for ((x, z) <- ArraySeq((500.0, 250.0), (501.0, 250.0), (30_000.0, 250.0), (400.0, 20_000.0), (5_000.0, 5_000.0))) assert(land.water(x, z) == 0 && land.height(x, z) < -1 && land.waters(x - 5, z - 5, 10).nonEmpty, s"$x, $z")
    for ((x, z) <- ArraySeq((-1.0, 230.0), (-3_000.0, 230.0), (100.0, 5_000.0))) assert(land.height(x, z) >= 1 && land.waters(x - 5, z - 5, 10).isEmpty, s"$x, $z")
  }

  test("what grows at the border of a region without a map goes on beyond it, and no street or roof does") {
    val region = Region.of("wood", streets = ArraySeq(Street.of(GroundLine.of(GroundPoint(0, 250), GroundPoint(500, 250)))), buildings = ArraySeq(Building.of(GroundShape.rectangle(480, 300, 499, 330))),
      areas = ArraySeq(RegionArea.of(GroundShape.rectangle(0, 0, 500, 200), AreaKind.Wood)))
    val map = new LandMap(x = 501, z = 0, step = 5, columns = 12, rows = 100)
    new InventedLand(region).fill(map)
    for (row <- 0 until 38) assert(map(0, row) == LandUse.Wood, s"row $row")
    for (row <- 42 until 100) assert(map(0, row) == LandUse.Yard || map(0, row) == LandUse.Meadow, s"row $row")
  }

  test("a shape is filled but for its holes, and what comes later lies on it") {
    val map = new LandMap(x = 0.5, z = 0.5, step = 1, columns = 20, rows = 20)
    val hole = FlatArray(GroundPoint(6, 6), GroundPoint(10, 6), GroundPoint(10, 10), GroundPoint(6, 10))
    map.fill(new GroundShape(GroundShape.rectangle(2, 3, 15, 17).outline, ArraySeq(hole)), LandUse.Wood)
    map.draw(new GroundLine(FlatArray(GroundPoint(0, 12), GroundPoint(20, 12))), width = 2, LandUse.Road)
    for (row <- 0 until 20; column <- 0 until 20) {
      val (x, z) = (column + 0.5, row + 0.5)
      val isIn = x > 2 && x < 15 && z > 3 && z < 17 && !(x > 6 && x < 10 && z > 6 && z < 10)
      val expected = if (z > 11 && z < 13) LandUse.Road else if (isIn) LandUse.Wood else LandUse.Fields
      assert(map(column, row) == expected, s"at $x, $z")
    }
  }

  test("a ragged shape that goes beyond the map is filled where it contains the middles") {
    val map = new LandMap(x = -40, z = -40, step = 1, columns = 80, rows = 80)
    val shape = new GroundShape(FlatArray.tabulate[GroundPoint](401) { i =>
      val angle = -2 * Math.PI * i / 401
      val far = 45 + 17 * Math.sin(angle * 7) + 3 * Math.cos(angle * 61)
      GroundPoint(far * Math.cos(angle) + 0.013, far * Math.sin(angle) + 0.007)
    })
    map.fill(shape, LandUse.Water)
    for (row <- 0 until 80; column <- 0 until 80)
      assert((map(column, row) == LandUse.Water) == shape.contains(column - 40, row - 40), s"at $column, $row")
  }

  test("a line that leans is as wide as it is told, everywhere along it") {
    val map = new LandMap(0, 0, step = 0.5, columns = 200, rows = 200)
    val (from, to) = (GroundPoint(10, 20), GroundPoint(80, 55))
    map.draw(new GroundLine(FlatArray(from, to)), width = 6, LandUse.Water)
    val way = (to - from) * (1 / (to - from).length)
    for (share <- 1 to 9; off <- -5 to 5) {
      val at = from + (to - from) * (share / 10.0) + way.right * off
      if (Math.abs(off) != 3) assert((map.at(at.x, at.z) == LandUse.Water) == (Math.abs(off) < 3), s"$off m beside it")
    }
  }

  for ((name, town) <- Seq("a village" -> TownKind(3, 7, 1, RoofCustom.usual), "an old town" -> TownKind(14, 14, 1, RoofCustom.usual), "blocks of flats" -> TownKind(2.5, 25, 0, RoofCustom.usual, GeoPoint.ofDegrees(55.7, 37.6))))
    test(s"in $name no house stands in another, and there are about as many as the map tells") {
      val side = 1000.0
      val around = land(town)
      val map = new LandMap(1, 1, 2, 500, 500)
      around.fill(map)
      val houses = new LandHouses(new LandQuarters(around), map, RegionHeights.level(0), 0, 0, side, kept = 1).plan.buildings
      val expected = town.perHectare * 100
      assert(houses.length > 0.4 * expected && houses.length < 1.3 * expected, s"${houses.length} houses for $expected")
      assert(houses.map(_.shape.area).min > 70, "a far house of the city is that large at least")
      for (house <- houses; other <- houses if (house ne other) && (house.shape.middle - other.shape.middle).length < 80) assert(!other.shape.contains(house.shape.middle.x, house.shape.middle.z))
    }

  test("trees stand between the houses, not in them") {
    val around = land(TownKind(5, 8, 1, RoofCustom.usual))
    val map = new LandMap(1, 1, 2, 250, 250)
    around.fill(map)
    val quarters = new LandQuarters(around)
    val houses = new LandHouses(quarters, map, RegionHeights.level(0), 0, 0, side = 500, kept = 1).plan.buildings
    val trees = new LandPlanting(map, quarters, houses, 0, 0, side = 500).trees
    assert(trees.size > 50)
    for (i <- 0 until trees.size; house <- houses) assert(!house.shape.contains(trees(i).x, trees(i).z))
  }

  /** a hill, 40 m over a water at 0 */
  private def shore(lakes: GroundShape*): LandAround = new LandAround {
    private val town = land(TownKind(5, 8, 1, RoofCustom.usual))
    export town.{fill, roadAngle, town}
    override def height(x: Double, z: Double): Double = 40
    override def waters(x: Double, z: Double, side: Double): ArraySeq[GroundShape] = ArraySeq(lakes *)
    override def water(x: Double, z: Double): Double = 0
  }

  test("the ground ends at the shore, not in teeth: with the water it covers the square once, and it comes down to the water in a bank") {
    val lake = new GroundShape(FlatArray.tabulate[GroundPoint](90)(i => GroundPoint(260 + 150 * Math.sin(i * Math.PI / 45), 240 + 110 * Math.cos(i * Math.PI / 45))))
    // another that goes on beyond the border, and lies on the first
    val river = GroundShape.rectangle(-300, 200.3, 170, 233.7)
    val ground = new LandGround(0, 0, 500, shore(lake, river))
    Using.resource(Arena.ofShared().nn) { arena =>
      val mesh = ground.mesh(using arena).get
      var seen = 0.0
      for (i <- 0 until mesh.indices.size by 3) {
        val Seq(a, b, c) = Seq(0, 1, 2).map(k => mesh.positions(mesh.indices(i + k)))
        val area = ((b.z - a.z) * (c.x - a.x) - (b.x - a.x) * (c.z - a.z)) / 2
        assert(area > -1e-2, "each is seen from above, or is a wall")
        // walls at the border lean out by 0.5 m and go down
        val isWall = Seq(a, b, c).exists(point => Math.abs(point.x) > 250.01 || Math.abs(point.z) > 250.01)
        if (!isWall) seen += Math.max(area, 0)
        for (point <- Seq(a, b, c)) assert(point.y <= 0.5 + 0.5 * 24 || point.y == 40 || isWall, s"a cliff at $point")
      }
      assert(Math.abs(seen + ground.water.getArea - 500 * 500) < 2, s"$seen m² of ground and ${ground.water.getArea} of water")
    }
  }

  test("a square of the open sea has no ground") {
    Using.resource(Arena.ofShared().nn)(arena => assert(new LandGround(0, 0, 500, shore(GroundShape.rectangle(-5000, -5000, 5000, 5000))).mesh(using arena).isEmpty))
  }
}
