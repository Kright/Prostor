package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** What is made of a region is kept on the disk by its key, which has the version of who reads the map. */
class RegionVersionSuite extends AnyFunSuite {
  test("cells that are read otherwise have another version") {
    assume(System.getProperty("os.arch") == "amd64", "a sine may have another last bit elsewhere")
    val cells = CellRange(-1, -1, 0, 0, RegionCell.side)
    val plans = for (town <- ArraySeq(InventedTowns.town(), InventedTowns.junctions, InventedTowns.coast)) yield town.plans(cells)
    val made = s"${CellReader.version} ${DataHash.hash(plans.flatMap(plan => cells.cells.map(plan(_))).map(DataHash.of).mkString)}"
    assert(made == "4 4e6db742e4ddeb2be4ed6a23ff818f43d7503488", s"raise `CellReader.version` by one, or who has run it before goes on seeing the old, and write here: $made")
  }

  test("maps of the ground that are drawn otherwise have another version") {
    val cells = CellRange(-1, -1, 0, 0, RegionCell.side)
    val maps = for (town <- ArraySeq(InventedTowns.town(), InventedTowns.junctions, InventedTowns.coast); plans = town.plans(cells);
                    block <- CellRange(-1, -1, 0, 0, GroundMap.side).cells) yield GroundMap.of(new RegionOfCells("town", cells, RegionHeights.level(0))(plans(_)), block)(plans(_)).things
    val made = s"${GroundMap.version} ${DataHash.hash(maps.map(java.util.Arrays.hashCode(_)).mkString(" "))}"
    assert(made == "1 9afeb072d75251eadfb8938b104aca8a775d74bf", s"raise `GroundMap.version` by one, or who has run it before goes on seeing the old, and write here: $made")
  }
}
