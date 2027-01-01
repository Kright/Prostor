package me.kright.prostor.region.surface

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.region.*
import me.kright.prostor.region.site.AlongLine
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class StandingRowSuite extends AnyFunSuite {
  private def line(points: (Double, Double)*): GroundLine = GroundLine.of(points.map((x, z) => GroundPoint(x, z))*)
  private def wall(points: (Double, Double)*): RegionRow = RegionRow.of(line(points*), RowKind.Wall, height = 2)
  private val service = Street.of(line((10, 100), (400, 100)), StreetKind.Service, width = 4)

  private def region(streets: ArraySeq[Street], rows: RegionRow*): Region = Region.of("walls", streets, rows = ArraySeq.from(rows))
  private def standing(streets: ArraySeq[Street], rows: RegionRow*): ArraySeq[StandingRow] = {
    val made = region(streets, rows*)
    made.cells.cells.flatMap(cell => StandingRow.of(made.cell(cell)))
  }
  private def ends(one: StandingRow): (GroundPoint, GroundPoint) = (one.row.line.points(0), one.row.line.points(one.row.line.points.size - 1))

  test("a wall across a carriageway is open there, by its width and a little more") {
    val Seq(north, south) = standing(ArraySeq(service), wall((200, 50), (200, 150))): @unchecked
    assert(!north.isOpenAtStart && north.isOpenAtEnd && south.isOpenAtStart && !south.isOpenAtEnd)
    assert(ends(north)(0) == GroundPoint(200, 50) && ends(south)(1) == GroundPoint(200, 150))
    for (end <- Array(ends(north)(1), ends(south)(0)); aside = Math.abs(end.z - 100)) assert(end.x == 200 && aside > 2.3 && aside < 3)
  }

  test("two walls that end at the middle of a street leave it open") {
    val both = standing(ArraySeq(service), wall((200, 50), (200, 100)), wall((200, 100), (200, 150)))
    assert(both.length == 2 && both(0).isOpenAtEnd && both(1).isOpenAtStart)
    assert(ends(both(0))(1).z < 97.7 && ends(both(1))(0).z > 102.3)
  }

  test("a path opens a wall for who walks") {
    val path = Street.of(line((10, 100), (400, 100)), StreetKind.Footway, width = 2)
    val Seq(north, south) = standing(ArraySeq(path), wall((200, 50), (200, 150))): @unchecked
    val wide = ends(south)(0).z - ends(north)(1).z
    assert(wide > 2.5 && wide < 3)
  }

  test("a path that crosses at a flat angle opens some metres, not all that it lies on") {
    val path = Street.of(line((10, 100), (400, 104)), StreetKind.Footway, width = 2)
    val pieces = standing(ArraySeq(path), wall((50, 102), (350, 102)))
    assert(pieces.length == 2 && ends(pieces(1))(0).x - ends(pieces(0))(1).x < 6)
  }

  test("a street with a pavement has it open too") {
    val street = Street.of(line((10, 100), (400, 100)), StreetKind.Secondary, width = 8)
    val Seq(north, south) = standing(ArraySeq(street), wall((200, 50), (200, 150))): @unchecked
    assert(ends(south)(0).z - ends(north)(1).z > 8 + 2 * GroundPlan.pavementWidth(street) - 0.1)
  }

  test("a wall under a bridge, over a tunnel, or at the end of a street that goes no further stays whole") {
    val across = wall((200, 50), (200, 150))
    val bridge = Street.of(line((140, 100), (260, 100)), StreetKind.Service, bridge = BridgeStructure.Beams)
    val roads = ArraySeq(Street.of(line((200, 60), (200, 140)), StreetKind.Primary), Street.of(line((10, 100), (140, 100)), StreetKind.Service), Street.of(line((260, 100), (400, 100)), StreetKind.Service))
    val under = wall((210, 50), (210, 150))
    for ((streets, row) <- ArraySeq((roads :+ bridge, under), (ArraySeq(service.copy(isTunnel = true, layer = -1)), across), (ArraySeq(Street.of(line((10, 100), (200, 100)), StreetKind.Service)), across))) {
      val stands = standing(streets, row)
      assert(stands.length == 1 && !stands.head.isOpenAtStart && !stands.head.isOpenAtEnd && ends(stands.head) == (row.line.points(0), row.line.points(1)))
    }
  }

  test("a wall at the end of a bridge, where the deck comes down to the ground, is open") {
    val bridge = Street.of(line((140, 100), (260, 100)), StreetKind.Service, bridge = BridgeStructure.Beams)
    val road = Street.of(line((10, 100), (140, 100)), StreetKind.Service)
    assert(standing(ArraySeq(road, bridge), wall((142, 50), (142, 150))).length == 2)
  }

  test("a wall along a street stands at its edge where it was in it, on its own side, and elsewhere as it was") {
    val Seq(one) = standing(ArraySeq(service), wall((50, 90), (100, 99), (300, 99), (350, 90))): @unchecked
    val points = one.row.line.points
    assert(ends(one) == (GroundPoint(50, 90), GroundPoint(350, 90)) && !one.isOpenAtStart && !one.isOpenAtEnd)
    AlongLine.every(one.row.line, from = 0, step = 1)((_, at, _) => assert(at.z < 98 && at.z >= 90, at))
    assert(points.size < 12)
  }

  test("what is left between two openings close to each other does not stand alone") {
    val path = Street.of(line((10, 104.2), (400, 104.2)), StreetKind.Footway, width = 2)
    val pieces = standing(ArraySeq(service, path), wall((200, 50), (200, 150)))
    assert(pieces.length == 2 && ends(pieces(1))(0).z > 105.5)
  }

  test("a wall on the border of two cells is open for both alike") {
    val street = Street.of(line((400, 100), (600, 100)), StreetKind.Service, width = 4)
    val pieces = standing(ArraySeq(street), wall((450, 50), (550, 150)))
    assert(pieces.length == 2)
    val (a, b) = (pieces.map(ends(_)(1)).minBy(_.x), pieces.map(ends(_)(0)).maxBy(_.x))
    assert(Math.abs((500 - a.x) - (b.x - 500)) < 0.01 && Math.abs((100 - a.z) - (b.z - 100)) < 0.01 && b.x - a.x > 5)
  }

  test("who drives through is stopped by the wall beside the opening alone") {
    val ground = new RegionGround(region(ArraySeq(service), wall((200, 50), (200, 150))), executor = null)
    ground.await(200, 100, radius = 10)
    for (x <- 190 to 210) {
      val at = Pga3dPoint(x, 0, 100)
      assert(ground.push(at, radius = 2) eq at)
    }
    val end = Pga3dPoint(200, 0, 97.5)
    val pushed = ground.push(end, radius = 0.5)
    assert(pushed.z > 97.6 && Math.hypot(Math.max(Math.abs(pushed.x - 200) - 0.175, 0), pushed.z - 97.4) > 0.49)
  }
}
