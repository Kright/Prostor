package me.kright.prostor.region

import me.kright.prostor.model.WorldCell
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class OwnBuildingsSuite extends AnyFunSuite {
  private def box(x: Double, z: Double, side: Double = 12): Building = Building.of(GroundShape.rectangle(x - side / 2, z - side / 2, x + side / 2, z + side / 2), levels = 2)
  private val (first, second, far) = (box(-20, 50), box(30, 50), box(200, 50))
  private val town = Region.of("town", buildings = ArraySeq(first, second, far, box(-400, -400)), spots = ArraySeq(RegionSpot.of(GroundPoint(33, 52), SpotKind.Tree), RegionSpot.of(GroundPoint(60, 90), SpotKind.Tree)))
  private val (west, east) = (WorldCell(-1, 0, RegionCell.side), WorldCell(0, 0, RegionCell.side))

  private def idsOf(region: Region, cell: WorldCell): Set[Long] = region.cell(cell).buildings.map(_.id).toSet

  test("houses of a district go, and new ones are seen over the border of a cell") {
    val own = box(-15, 52, side = 20)
    val changed = town.withBuildings("mine", ArraySeq(own), within = GroundShape.rectangle(-60, 0, 60, 100))
    assert(idsOf(changed, west) == Set(own.id) && idsOf(changed, east) == Set(far.id))
    for (cell <- ArraySeq(west, east)) assert(changed.cell(cell).footprints.map(_.middle).toSet == (if (cell == west) Set(own.foot) else Set(own.foot, far.foot)))
  }

  test("without a district only what stands in the way goes, a tree too") {
    val own = box(33, 52)
    val changed = town.withBuildings("mine", ArraySeq(own))
    assert(idsOf(changed, west) == Set(first.id) && idsOf(changed, east) == Set(own.id, far.id))
    assert(changed.cell(west).footprints.map(_.middle).toSet == Set(first.foot, own.foot))
    assert(changed.cell(east).spots.map(_.place) == ArraySeq(GroundPoint(60, 90)))
  }

  test("other houses under the same key are another region, and all else goes on") {
    val (one, other) = (town.withBuildings("mine", ArraySeq(box(100, 100))), town.withBuildings("mine", ArraySeq(box(100, 101))))
    assert(one.key != other.key && one.key.startsWith(town.key) && one.cells == town.cells && (one.heights eq town.heights))
  }

  test("a new house outside of the region, or two in one place, are told in words") {
    assert(intercept[IllegalArgumentException](town.withBuildings("mine", ArraySeq(box(5000, 0)))).getMessage.nn.contains("stands outside of the region"))
    assert(intercept[IllegalArgumentException](town.withBuildings("mine", ArraySeq(box(100, 100), box(103, 100)))).getMessage.nn.contains("in one place"))
  }

  test("a changed cell keeps its square") {
    val white = town.changed("white 1")(cell => cell.copy(buildings = cell.buildings.map(_.copy(name = "white"))))
    assert(white.cell(east).buildings.forall(_.name == "white") && white.key == s"${town.key} white 1")
    assert(intercept[IllegalArgumentException](town.changed("moved")(_.copy(square = west)).cell(east)).getMessage.nn.contains("stays in its place"))
  }
}
