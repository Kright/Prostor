package me.kright.prostor.region.traffic

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.region.ListedCells.line
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class SailingSuite extends AnyFunSuite {
  private def river(south: Double, kinds: ArraySeq[BoatKind] = kinds): BoatWater = {
    val region = Region.of("river",
      streets = ArraySeq(Street.of(line((300, -200), (300, south + 100)), bridge = BridgeStructure.Beams)),
      waters = ArraySeq(RegionWater.of(GroundShape.rectangle(-900, -100, 900, south), WaterKind.River)))
    BoatWater.of(region.cells, region.cells.cells.map(region.cell), RegionHeights.level(20, waterLevel = 17), kinds)
  }

  private val kinds = ArraySeq.tabulate(12)(i => if (i % 3 == 0) BoatKind.Ship else BoatKind.Launch)

  test("boats go up and down a river for an hour, and neither ashore nor through a bridge") {
    val sailing = new Sailing(river(south = 100), kinds)
    val eye = Pga3dPoint(0, 30, 0)
    for (_ <- 0 until 2000) sailing.follow(eye, 0.01)
    val sides = sailing.x.map(_ > 300)
    assert(sailing.present > 8)
    var (metres, seconds) = (0.0, 0.0)
    for (_ <- 0 until 36000) {
      val before = sailing.x.clone
      sailing.follow(eye, 0.1)
      for (i <- kinds.indices if sailing.isThere(i)) {
        assert(Math.abs(sailing.z(i)) < 100 - kinds(i).half && Math.abs(sailing.x(i)) < 900)
        assert((sailing.x(i) > 300) == sides(i))
        metres += Math.abs(sailing.x(i) - before(i))
        seconds += 0.1
      }
    }
    assert(metres / seconds > 0.7, "m/s along the river on the average")
  }

  test("gondolas go along a canal of sixteen metres, water buses find no room there") {
    val ofCanals = ArraySeq.tabulate(12)(i => if (i % 4 == 0) BoatKind.WaterBus else BoatKind.Gondola)
    val sailing = new Sailing(river(south = -84, ofCanals), ofCanals)
    var (metres, seconds) = (0.0, 0.0)
    for (_ <- 0 until 36000) {
      val before = sailing.x.clone
      val were = sailing.isThere.clone
      sailing.follow(Pga3dPoint(0, 30, 0), 0.1)
      for (i <- ofCanals.indices if sailing.isThere(i) && were(i)) {
        assert(ofCanals(i) == BoatKind.Gondola)
        assert(Math.abs(sailing.z(i) + 92) < 8 - BoatKind.Gondola.half)
        metres += Math.abs(sailing.x(i) - before(i))
        seconds += 0.1
      }
    }
    assert(sailing.present == 9)
    assert(metres / seconds > 0.7, "m/s along the canal on the average")
  }

  test("a brook has no boats") {
    val sailing = new Sailing(river(south = -80), kinds)
    for (_ <- 0 until 2000) sailing.follow(Pga3dPoint(0, 30, 0), 0.1)
    assert(sailing.present == 0)
  }
}
