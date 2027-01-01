package me.kright.prostor.scenery

import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class SceneryGroundSuite extends AnyFunSuite {
  test("the ground carries at the height at which it is drawn, on kerbs, at borders of cells, on a bridge and under it") {
    val region = SketchedRegion.withAll
    val ground = new RegionGround(region, executor = null)
    val told = region.cells.cells.map(GroundPicture.compare(ground, _, places = 3000))
    val wrong = told.flatMap(_.wrong)
    assert(wrong.isEmpty, wrong.take(20).mkString(s"${wrong.size}\n", "\n", ""))
    assert(told.map(_.onBridge).sum > 100 && told.map(_.underBridge).sum > 50)
  }

  test("so it is in a village out of lists by the sea, whose houses are not gone through") {
    val house = Building.of(GroundShape.rectangle(10, -40, 24, -30), levels = 2)
    val village = Region.of("village",
      streets = ArraySeq(Street.of(GroundLine.of(GroundPoint(-200, 0), GroundPoint(200, 0)), StreetKind.Secondary), Street.of(GroundLine.of(GroundPoint(0, 0), GroundPoint(0, -200)))),
      buildings = ArraySeq(house),
      waters = ArraySeq(RegionWater.of(GroundShape.rectangle(-400, 20, 400, 400), WaterKind.Sea)),
      ground = at => 3 + 0.05 * Math.max(-at.z, 0))
    val ground = new RegionGround(village, executor = null)
    val told = village.cells.cells.map(GroundPicture.compare(ground, _, places = 2000))
    assert(told.flatMap(_.wrong).isEmpty)

    val under = new RegionPoint
    ground.floorAt(0, 100, 200, under)
    assert(under.kind == RegionGroundKind.Water && under.water > 0.5)
    val within = house.foot.at(village.heights.land(house.foot.x, house.foot.z) + 1)
    assert(ground.buildingAt(within) == house && (ground.push(within.copy(x = 10.2), radius = 0.5) ne within))
    assert(Math.abs(ground.push(within.copy(x = 9.8), radius = 0.5).x - 9.5) < 1e-9)
  }
}
