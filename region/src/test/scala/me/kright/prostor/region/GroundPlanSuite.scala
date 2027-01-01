package me.kright.prostor.region

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.ListedCells.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class GroundPlanSuite extends AnyFunSuite {
  private def groundOf(cell: RegionCell): (Double, Double) => RegionGroundKind = {
    val ground = GroundPlan.of(cell)
    val probe = new GroundProbe(ground.pieces)
    assert(ground.failed == 0)
    (x, z) => ground.uses(probe.regionAt(x, z))
  }

  /** of four, a T, a bend, a sharp Y, a ring, an end */
  private lazy val junctions: (Double, Double) => RegionGroundKind = {
    val ring = ArraySeq((444.0, 110.0), (440.0, 120.0), (430.0, 124.0), (420.0, 120.0), (416.0, 110.0), (420.0, 100.0), (430.0, 96.0), (440.0, 100.0))
    groundOf(cell(ArraySeq(
      Street.of(line((-80, 250), (120, 250), (250, 250), (380, 250), (580, 250)), StreetKind.Secondary),
      Street.of(line((120, -80), (120, 120), (120, 250), (120, 400), (120, 580))),
      Street.of(line((120, 120), (250, 120), (250, 250)), isOneWay = true),
      Street.of(line((250, 250), (300, 330), (330, 460), (330, 580)), StreetKind.Tertiary),
      Street.of(line((300, 330), (420, 340)), StreetKind.Service),
      Street.of(line(ring :+ ring.head*), StreetKind.Tertiary, isOneWay = true).copy(isRoundabout = true),
      Street.of(line((430, 124), (430, 180), (380, 250)), StreetKind.Tertiary),
      Street.of(line((430, 96), (430, -80))),
      Street.of(line((120, 400), (280, 400)), StreetKind.Service))))
  }

  test("streets meet without a hole, and the corner of a junction is round") {
    for (place <- ArraySeq((120.0, 250.0), (250.0, 120.0), (250.0, 250.0), (300.0, 330.0))) assert(junctions.tupled(place) == RegionGroundKind.Roadway, place)

    val ground = groundOf(cell(ArraySeq(Street.of(line((100, 250), (400, 250))), Street.of(line((250, 100), (250, 400))))))
    for (x <- ArraySeq(-1, 1); z <- ArraySeq(-1, 1)) {
      assert(ground(250 + x * 3.5, 250 + z * 3.5) == RegionGroundKind.Roadway, s"$x $z")
      assert(ground(250 + x * 12, 250 + z * 12) != RegionGroundKind.Roadway, s"$x $z")
    }
  }

  test("a ring has an island, and a street that ends has its end") {
    assert(junctions(430, 110) != RegionGroundKind.Roadway && junctions(430, 124) == RegionGroundKind.Roadway && junctions(444, 110) == RegionGroundKind.Roadway)
    assert(junctions(279, 400) == RegionGroundKind.Roadway && junctions(290, 400) != RegionGroundKind.Roadway)
  }

  test("a pavement lies along a street that has one, and there is none where it is a line of its own") {
    val street = Street.of(line((50, 250), (450, 250)))
    val along = groundOf(cell(ArraySeq(street)))
    assert(along(250, 250) == RegionGroundKind.Roadway && along(250, 254) == RegionGroundKind.Pavement && along(250, 246) == RegionGroundKind.Pavement)

    val byLine = groundOf(cell(ArraySeq(street.copy(sidewalk = StreetSides.None), Street.of(line((50, 262), (450, 262)), StreetKind.Sidewalk))))
    assert(byLine(250, 262) == RegionGroundKind.Pavement && !Set(RegionGroundKind.Pavement, RegionGroundKind.Roadway).contains(byLine(250, 245)))
  }

  test("a pavement reaches up to a house near it, also to one of parts") {
    val house = Building.of(GroundShape.rectangle(100, 260, 200, 300))
    for (houses <- ArraySeq(ArraySeq(house), ArraySeq(house, house.copy(id = 1)))) {
      val at = groundOf(cell(ArraySeq(Street.of(line((50, 250), (450, 250))).copy(sidewalk = StreetSides.None), Street.of(line((50, 256), (450, 256)), StreetKind.Sidewalk)), houses))
      assert(at(150, 259) == RegionGroundKind.Pavement && at(300, 259) == RegionGroundKind.Yard, s"${houses.length} parts")
    }
  }

  test("a street goes over a park, a park over a yard, and a river has its bed") {
    val at = groundOf(cell(
      streets = ArraySeq(Street.of(line((50, 250), (450, 250)))),
      areas = ArraySeq(RegionArea.of(GroundShape.rectangle(100, 100, 400, 400), AreaKind.Park)),
      waters = ArraySeq(RegionWater.of(GroundShape.rectangle(420, 20, 480, 80), WaterKind.River))))
    assert(at(250, 250) == RegionGroundKind.Roadway && at(250, 300) == RegionGroundKind.Park && at(450, 50) == RegionGroundKind.Water)
    assert(!at(250, 450).isPaved && at(250, 450) != RegionGroundKind.Park)
  }

  test("a town is covered once, and cells side by side fit to the vertex") {
    val town = GridTown.region()
    val grounds = town.cells.cells.map(cell => cell -> GroundPlan.of(town.cell(cell))).toMap
    for ((cell, ground) <- grounds) {
      assert(ground.failed == 0 && ground.pieces.broken == 0, cell)
      assert(Math.abs(new GroundProbe(ground.pieces).areas.sum.abs - RegionCell.side * RegionCell.side) < 1e-3, cell)
      assert(ground.uses.forall(_ != RegionGroundKind.Open), cell)
    }
    def border(cell: WorldCell)(isOnBorder: GroundPoint => Boolean): Set[GroundPoint] = new GroundProbe(grounds(cell).pieces).borderPoints(isOnBorder)
    for (z <- ArraySeq(-1, 0)) assert(border(WorldCell(-1, z, RegionCell.side))(_.x == 0) == border(WorldCell(0, z, RegionCell.side))(_.x == 0), s"row $z")
    for (x <- ArraySeq(-1, 0)) assert(border(WorldCell(x, -1, RegionCell.side))(_.z == 0) == border(WorldCell(x, 0, RegionCell.side))(_.z == 0), s"column $x")
  }

  test("the ground from afar has less in it and still covers the cell") {
    val plan = GridTown.region().cell(WorldCell(-1, -1, RegionCell.side))
    val (near, far) = (GroundPlan.of(plan), GroundPlan.of(plan, isCoarse = true))
    assert(far.pieces.triangles < near.pieces.triangles)
    assert(Math.abs(new GroundProbe(far.pieces).areas.sum.abs - RegionCell.side * RegionCell.side) < 1e-3)
  }
}
