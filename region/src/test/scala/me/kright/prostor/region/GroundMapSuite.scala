package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{CellRange, WorldCell}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class GroundMapSuite extends AnyFunSuite {
  private val cells = CellRange(0, 0, 3, 1, RegionCell.side)
  private val block = WorldCell(0, 0, GroundMap.side)
  private val region = new RegionOfCells("sketch", cells, RegionHeights.level(0))(square => RegionCell(square, RegionHeights.level(0),
    streets = ArraySeq(Street(1, new GroundLine(FlatArray(GroundPoint(-10, 300), GroundPoint(2010, 300))), Array(1L, 2L), StreetKind.Primary, width = 14, lanes = 4)),
    areas = ArraySeq(RegionArea(2, GroundShape.rectangle(100, 100, 1900, 700), AreaKind.Wood, 1800 * 600)),
    waters = ArraySeq(RegionWater(3, GroundShape.rectangle(1200, 200, 1300, 600), WaterKind.Lake)),
    footprints = ArraySeq(GroundShape.rectangle(400, 400, 412, 410), GroundShape.rectangle(600, 400, 660, 440))))

  private def requireRight(map: GroundMap): Unit = {
    def kindAt(x: Double, z: Double): Int = map.at(x, z)

    assert(kindAt(50, 50) == RegionGroundKind.Yard.ordinal, "where the map is silent")
    assert(kindAt(500, 150) == RegionGroundKind.Wood.ordinal)
    assert(kindAt(500, 300) == RegionGroundKind.Roadway.ordinal, "a road lies on a wood")
    assert(kindAt(1250, 500) == RegionGroundKind.Water.ordinal)
    assert(kindAt(406, 405) == GroundMap.roof && kindAt(630, 420) == GroundMap.wideRoof)
    assert(kindAt(2500, 100) == GroundMap.unknown && kindAt(100, 1500) == GroundMap.unknown, "beyond the region")
  }

  test("what lies in a square is seen from above, over the borders of its cells, and nothing is told beyond the region") {
    val map = region.groundMap(block, GroundMap.most)
    requireRight(map)
    val wood = map.things.count(_ == RegionGroundKind.Wood.ordinal) * map.step * map.step
    assert(Math.abs(wood - (1800 * 600 - 1800 * 14 - 100 * 400 + 100 * 14 - 120 - 2400)) < 0.02 * wood)
  }

  test("with fewer points it tells the same") {
    requireRight(region.groundMap(block, GroundMap.most / 4))
    assert(region.groundMap(block, 16).things.length == 256)
  }

  test("a square of another side is refused") {
    assertThrows[IllegalArgumentException](region.groundMap(WorldCell(0, 0, 500), 16))
  }
}
