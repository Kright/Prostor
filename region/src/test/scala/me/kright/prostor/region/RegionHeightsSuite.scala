package me.kright.prostor.region

import me.kright.prostor.model.CellRange
import org.scalatest.funsuite.AnyFunSuite

class RegionHeightsSuite extends AnyFunSuite {
  private val cells = CellRange(-1, -1, 0, 0, RegionCell.side)
  private val river = RegionWater(1, GroundShape.rectangle(100, -500, 180, 500), WaterKind.River)

  test("houses are cut off a slope, and the slope stays") {
    def slope(x: Double): Double = 200 + x * 0.1
    val heights = RegionHeights.of(cells, at => slope(at.x) + (if (Math.floorMod(Math.round(at.x), 80L) < 40 && Math.floorMod(Math.round(at.z), 80L) < 40) 15 else 0), Iterator.empty)

    for (x <- -400 to 400 by 37; z <- -400 to 400 by 41) assert(Math.abs(heights.bed(x, z) - slope(x)) < 4.5, s"at $x, $z")
    assert(heights.waterLevel == Double.NegativeInfinity)
  }

  test("a river lies in a bed, lower than its banks, and falls as they do") {
    val falling = RegionHeights.of(cells, at => 200 - at.z * 0.02 + Math.abs(at.x - 140) * 0.05, Iterator(river))

    for (z <- -400 to 400 by 100) {
      assert(falling.bed(140, z) < falling.water(140, z) - 1.5)
      assert(falling.bed(80, z) > falling.water(80, z) && falling.bed(200, z) > falling.water(200, z))
    }
    assert(falling.water(140, -400) - falling.water(140, 400) > 10)
  }

  test("a river that hardly falls is level") {
    val still = RegionHeights.of(cells, at => 200 - at.z * 0.001 + Math.abs(at.x - 140) * 0.05, Iterator(river))
    assert(still.water(140, -400) == still.water(140, 400) && still.water(140, 0) == still.waterLevel)
  }

  test("a pit of broken heights at the edge of a river is no pit in it") {
    def bank(at: GroundPoint): Double = 200 + Math.abs(at.x - 140) * 0.05
    val whole = RegionHeights.of(cells, bank, Iterator(river))
    val broken = RegionHeights.of(cells, at => if (Math.hypot(at.x - 160, at.z) < 40) -296 else bank(at), Iterator(river))
    for (z <- -400 to 400 by 40) assert(Math.abs(broken.water(140, z) - whole.water(140, z)) < 1 && Math.abs(broken.bed(140, z) - whole.bed(140, z)) < 1, z)
  }

  test("a sea lies at 0 over whatever floor the data have, and a river comes down to it") {
    val sea = RegionWater(2, GroundShape.rectangle(-500, 200, 500, 500), WaterKind.Sea)
    val shore = RegionHeights.of(cells, at => if (at.z > 200) -40 else (200 - at.z) * 0.02 + Math.abs(at.x - 140) * 0.05, Iterator(river, sea))
    assert(shore.waterLevel == 0 && shore.water(0, 350) == 0 && shore.bed(0, 400) < -1.5 && shore.bed(-200, 100) > 0)
    assert(shore.water(140, -400) > 5)
  }

  test("a sea to the edge of a place is as deep there as in the middle, and goes on beyond it, but not over a shore there") {
    val sea = RegionWater(2, GroundShape.rectangle(-500, -500, 500, 500), WaterKind.Sea)
    for (step <- Vector(10.0, 20.0, 37.0); floor <- Vector(0, -40)) {
      val open = RegionHeights.of(cells, at => if (at.x > 700) 30 else floor, Iterator(sea), step)
      for (along <- -500 to 500 by 10; edge <- Vector(-500, 500); (x, z) <- Vector((edge, along), (along, edge)))
        assert(open.bed(x, z) == open.bed(0, 0) && open.water(x, z) == 0, s"at $x, $z by $step m")
      for (z <- -900 to 900 by 50; x <- Vector(-900, 0, 550)) assert(open.bed(x, z) < -1, s"at $x, $z by $step m")
      assert(open.bed(900, 0) > 25)
    }
  }

  test("a river is as deep at the edge of a place as within it") {
    val level = RegionHeights.of(cells, at => 200 + Math.abs(at.x - 140) * 0.05, Iterator(river))
    for (z <- Vector(-500, 500)) assert(Math.abs(level.bed(140, z) - level.bed(140, 0)) < 0.1 && level.bed(140, z) < level.water(140, z) - 1.5)
  }

  test("a pond on a hill has its own level, whatever river flows under it") {
    val pond = RegionWater(3, GroundShape.rectangle(-140, -20, -100, 20), WaterKind.Lake)
    val steep = RegionHeights.of(cells, at => 200 + Math.max(0, 100 - at.x) * 0.5, Iterator(river, pond))
    assert(Math.abs(steep.water(-120, 0) - 300) < 12 && Math.abs(steep.water(140, 0) - 200) < 3)
    assert(steep.bed(-120, 0) > 285)
  }

  test("a pond on a hill neither floods nor lifts the streets in the valley") {
    val pond = RegionWater(3, GroundShape.rectangle(-140, -20, -100, 20), WaterKind.Lake)
    val valley = RegionHeights.of(cells, at => 200 + Math.max(0, 100 - at.x) * 0.1, Iterator(pond))
    for (x <- -400 to 400 by 13; z <- -400 to 400 by 13 if Math.abs(x + 120) > 70 || Math.abs(z) > 70) {
      assert(valley.water(x, z) <= valley.bed(x, z) + 1e-9, s"at $x, $z")
      assert(valley.land(x, z) == valley.bed(x, z), s"at $x, $z")
    }
  }

  test("dry land by a cliff, for which the data have the floor of the sea, lies over the sea") {
    val sea = RegionWater(2, GroundShape.rectangle(-500, 200, 500, 500), WaterKind.Sea)
    val cliff = RegionHeights.of(cells, at => if (at.z > 150) -180 else 60, Iterator(sea))
    for (x <- -400 to 400 by 50; z <- -400 to 190 by 10) assert(cliff.bed(x, z) > 0, s"at $x, $z")
  }

  test("canals between houses are one and level, and the ground beside them is no roof") {
    val canals = for (i <- -4 to 4) yield RegionWater(10 + i, GroundShape.rectangle(i * 100 - 10, -500, i * 100 + 10, 500), WaterKind.Canal)
    val roofs = RegionHeights.of(cells, at => if (Math.abs(at.z) < 60) 0 else 6 + 2 * Math.sin(at.x / 50), canals.iterator)
    assert(roofs.water(0, 0) == roofs.water(0, 400) && roofs.water(0, 400) == roofs.water(300, -300) && Math.abs(roofs.water(0, 0)) < 1)
    for (x <- -350 to 350 by 100; z <- -400 to 400 by 100) assert(roofs.bed(x, z) > roofs.water(x, z) && roofs.bed(x, z) < 4, s"at $x, $z")
  }

  test("a beach goes down to the sea without a ditch") {
    val sea = RegionWater(2, GroundShape.rectangle(-500, 200, 500, 500), WaterKind.Sea)
    val beach = RegionHeights.of(cells, at => (120 - at.z) * 0.07, Iterator(sea))
    for (x <- -400 to 400 by 50; z <- -400 to 190 by 10) assert(beach.bed(x, z) > 0.7 && beach.bed(x, z + 5) < beach.bed(x, z - 5) + 0.1, s"at $x, $z")
  }

  test("a plain has no water, or has it at one level") {
    assert(RegionHeights.level(7).water(3, 4) == 7 && RegionHeights.level(7).land(3, 4) == 7 && RegionHeights.level(7).waterLevel == Double.NegativeInfinity)
    assert(RegionHeights.level(0, -10).water(3, 4) == -10 && RegionHeights.level(0, -10).bed(3, 4) == 0)
  }
}
