package me.kright.prostor.osm

import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Path

/** The listing of the README compiles; it asks the servers, so it is not run. */
class OsmReadmeSuite extends AnyFunSuite {
  private def build(shape: GroundShape, from: Double, walls: Double): Unit = assert(shape.area > 0 && walls > 0 && !from.isNaN)

  private def buildCell(cache: Path): Unit = {
    val place = Place.read("50.0865,14.4114", size = 2000)                      // or a link, a box, a file, a name
    val region = OsmRegion.open(place, cache, told = println(_))                // seconds to minutes the first time, then half a second
    val cell = region.cell(RegionCell.at(GroundPoint(0, 0)))                    // on any thread
    for (house <- cell.buildings) build(house.shape, from = cell.heights.land(house.foot.x, house.foot.z) + house.minHeight, walls = house.eaves - house.minHeight)
  }

  test("the words of the README on the picture are those of the code") {
    assert(OsmRegion.attribution == "© OpenStreetMap contributors" && ((cache: Path) => buildCell(cache)) != null)
  }
}
