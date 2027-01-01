package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files

class HeightsFileSuite extends AnyFunSuite {
  test("heights come from the disk as they went there") {
    val river = RegionWater(1, GroundShape.rectangle(100, -500, 180, 500), WaterKind.River)
    val file = Files.createTempFile("ground", ".heights").nn
    try {
      val heights = RegionHeights.of(CellRange(-1, -1, 0, 0, RegionCell.side), at => 200 + at.x * 0.03, Iterator(river))
      HeightsFile.write(heights, file)
      val read = HeightsFile.read(file)
      for (x <- -600 to 600 by 97) assert(Math.abs(read.bed(x, x) - heights.bed(x, x)) < 1e-4 && Math.abs(read.water(x, x) - heights.water(x, x)) < 1e-4)
      assert(read.waterLevel == heights.waterLevel)
    } finally Files.delete(file)
  }
}
