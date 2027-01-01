package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import scala.collection.immutable.ArraySeq
import scala.jdk.StreamConverters.*
import scala.util.{Random, Using}

class TiledHeightsSuite extends AnyFunSuite {
  test("tiles have the heights of one grid to the millimetre, coarser ones every fourth point of it, and the open sea has none") {
    val cells = CellRange(-24, -20, 23, 27, RegionCell.side)
    val waters = ArraySeq.from(-19 to 9).map(i => RegionWater(1, GroundShape.rectangle(200 + 60 * i, i * 500, 330 + 60 * i, i * 500 + 510), WaterKind.River)) :+
      RegionWater(2, GroundShape.rectangle(-12_000, 5000, 12_000, 14_000), WaterKind.Sea)
    def terrain(at: GroundPoint): Double = if (at.z > 5000) -20 else (5000 - at.z) * 0.02 + 30 * Math.sin(at.x / 1300) * Math.cos(at.z / 1100) + 40
    val maker = new HeightsMaker(cells, terrain, _ => waters, step = 20)
    val folder = Files.createTempDirectory("heights").nn
    try {
      TiledHeights.write(maker, folder.resolve("tiles").nn)
      val (tiled, whole) = (TiledHeights.read(folder.resolve("tiles").nn), maker.all)
      val random = new Random(1)
      for (_ <- 0 until 20_000) {
        val (x, z) = (random.nextDouble() * 27_000 - 13_500, random.nextDouble() * 27_000 - 12_000)
        val differences = ArraySeq(tiled.bed(x, z) - whole.bed(x, z), tiled.water(x, z) - whole.water(x, z), tiled.land(x, z) - whole.land(x, z), (tiled.bedNormal(x, z) - whole.bedNormal(x, z)).norm)
        assert(differences.forall(Math.abs(_) < 1e-3), s"at $x, $z: $differences")
      }
      assert(tiled.waterLevel == 0)

      val (coarse, corner) = (tiled.coarser(300), whole.beds)
      for (row <- 0 to 300 by 7; column <- 0 to 300 by 7; (x, z) = (corner.x + 80 * column, corner.z + 80 * row)) assert(Math.abs(coarse.bed(x, z) - whole.bed(x, z)) < 1e-3 && Math.abs(coarse.water(x, z) - whole.water(x, z)) < 1e-3)
      assert((tiled.coarser(10) eq tiled) && coarse.waterLevel == 0)

      val count = Using.resource(Files.list(folder.resolve("tiles")).nn)(_.toScala(ArraySeq)).count(_.getFileName.toString.startsWith("1 "))
      assert(count == 7 * 4, "the three southern rows are sea")
    } finally WholeFile.deleteFolder(folder)
  }
}
