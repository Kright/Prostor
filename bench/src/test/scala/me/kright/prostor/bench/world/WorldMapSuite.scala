package me.kright.prostor.bench.world

import me.kright.prostor.bench.given
import me.kright.gametools.pga3d.Pga3dPoint
import org.scalatest.funsuite.AnyFunSuiteLike

import java.lang.foreign.Arena
import java.nio.file.Files
import scala.jdk.CollectionConverters.*
import scala.util.Using

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.ModelImport

class WorldMapSuite extends AnyFunSuiteLike {
  private val map = new WorldMap(seed = 1)

  test("10 000 lamps, and a tile under each place of the road") {
    assert(map.lampCount >= 10_000)
    for (run <- WorldRun.all; at <- BigDecimal(0) until BigDecimal(run.seconds) by 0.5) {
      val place = run.place(map, at.toDouble)
      assert(map.tileAt(place) != null, s"${run.name} at $at s: $place")
    }
  }

  test("tiles share their edges") {
    val (one, next) = (map.tiles(4), map.tiles(4 + WorldMap.columns))
    assert(one.box.max.z == next.box.min.z && one.box.min.x == next.box.min.x)
    assert(one.distanceTo(Pga3dPoint(one.box.max.x + 3, 500, one.box.max.z + 4)) == 5)
  }

  test("a tile of a seed is the same bytes each time, another tile is another; what is written is read as it was made") {
    def written(tile: WorldTile): Map[String, Seq[Byte]] = {
      val folder = Files.createTempDirectory("world")
      try Using.resource(Arena.ofShared()) { memory =>
        given Arena = memory
        val shared = new SharedMaterials(side = 16, compress = true, _.run())
        val made = ModelImport.prepare(new TileModels(map, shared, side = 16)(tile), _.run())
        val files = new GltfFiles(folder)
        files.write(tile.name, made)
        val read = GltfReader.read(files.fileOf(tile.name))
        assert(read.notes.isEmpty)
        assert((read.box.min - made.box.min).norm < 1e-3 && (read.box.max - made.box.max).norm < 1e-3)
        Using.resource(Files.list(folder))(_.iterator.asScala.map(file => file.getFileName.toString -> Files.readAllBytes(file).toSeq).toMap)
      } finally {
        Using.resource(Files.list(folder))(_.iterator.asScala.toArray).foreach(Files.delete)
        Files.delete(folder)
      }
    }

    val town = map.tiles.find(_.kind == TileKind.Town).get
    val wood = map.tiles.find(_.kind == TileKind.Wood).get
    val first = written(town)
    assert(first == written(town))
    val own = first.keySet -- written(wood).keySet
    assert(own.count(_.endsWith(".dds")) >= 5 * 3)
  }
}
