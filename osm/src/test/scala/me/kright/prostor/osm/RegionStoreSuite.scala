package me.kright.prostor.osm

import me.kright.prostor.model.WorldCell
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import java.time.LocalDate
import scala.collection.immutable.ArraySeq
import scala.jdk.StreamConverters.*
import scala.util.Using

class RegionStoreSuite extends AnyFunSuite {
  /** a coast from the north to the south, the sea to the west of it, streets and houses to the east */
  private val map: MapSketch = {
    val map = new MapSketch
    map.line("natural" -> "coastline")((300, -9000), (310, 0), (290, 9000))
    for (z <- -4000 to 4000 by 400) map.line("highway" -> "residential")((400, z), (4000, z))
    for (x <- 500 to 3900 by 200; z <- -3900 to 3900 by 400) map.box("building" -> "yes", "building:levels" -> "3")(x, z, x + 12, z + 9)
    map
  }

  private def withCache(use: Path => Unit): Unit = {
    val folder = Files.createTempDirectory("cells").nn
    try use(folder) finally WholeFile.deleteFolder(folder)
  }

  private def place(size: Double): Place = Place.around("coast", map.middle, size)

  private def fill(store: RegionStore): Unit = store.alone {
    Using.resource(new SideBySide(4))(new PieceCutter(MapPiece.of(map.map, map.frame), _, isOpenSea = false, _ => ()).cut(store.missing, store.write))
    store.keep(MapSource(ArraySeq.empty, ArraySeq.empty, LocalDate.of(2025, 5, 5).nn, "a sketch"))
  }

  private def told(features: MapFeatures | Null): Vector[String] = {
    val all = features.nn
    (all.lines.map(line => s"${line.id} ${line.tags} ${line.nodes.mkString(",")}") ++ all.areas.map(area => s"${area.id} ${area.tags} ${area.wholeArea} ${area.shape.area} ${area.shape.toJts.norm}")).sorted.toVector
  }

  private def filesOf(store: RegionStore): ArraySeq[String] = Using.resource(Files.list(store.folder).nn)(_.toScala(ArraySeq)).map(_.getFileName.toString).filter(_.endsWith(".block"))

  test("cells lie on the disk by blocks as they were cut, and of the open sea there is no file") {
    withCache { cache =>
      val store = RegionStore.of(place(12_000), cache)
      val cut = scala.collection.concurrent.TrieMap.empty[WorldCell, MapFeatures]
      Using.resource(new SideBySide(4))(new PieceCutter(MapPiece.of(map.map, map.frame), _, isOpenSea = false, _ => ()).cut(store.missing, (_, cells) => cut ++= cells))
      fill(store)
      val read = RegionStore.of(place(12_000), cache)
      assert(read.missing.isEmpty && read.day.toString == "2025-05-05")
      for (cell <- read.place.cells.cells) assert(told(read.features(cell)) == told(cut(cell)), cell)

      val (sea, land) = read.place.cells.cells.partition(read.isOpenSea)
      assert(sea.toSet == read.place.cells.cells.filter(_.east <= 0).toSet && land.length == 13 * 24 - 24)
      val blocks = filesOf(read).map(_.takeWhile(_ != ' ').toInt)
      assert(blocks.forall(_ >= 0) && blocks.length == 2 * 4, "none to the west of the coast")
    }
  }

  test("a map of the ground is the same from the disk as out of the cells, and a wide square is open sea if all of it is") {
    withCache { cache =>
      val store = RegionStore.of(place(12_000), cache)
      fill(store)
      val fromCells = new OsmRegion(store.place, store, RegionHeights.level(0))
      val fromDisk = new OsmRegion(store.place, store, RegionHeights.level(0), maps = Files.createDirectories(cache.resolve("maps")))
      for (block <- ArraySeq(WorldCell(0, 0, GroundMap.side), WorldCell(-1, -1, GroundMap.side), WorldCell(1, -2, GroundMap.side))) {
        val made = fromCells.groundMap(block, GroundMap.most)
        GroundMapFile.write(made, cache.resolve("maps").resolve(s"${block.ix} ${block.iz}"))
        for (along <- ArraySeq(GroundMap.most, GroundMapFile.few))
          assert(fromDisk.groundMap(block, along).things.sameElements(made.coarser(GroundMap.most / along).things), s"$block, $along points")
      }
      assert(fromDisk.groundMap(WorldCell(0, 0, GroundMap.side), 16).at(3000, 3000) != GroundMap.unknown)
      val coast = fromDisk.groundMap(WorldCell(0, 0, GroundMap.side), 256)
      assert(coast.at(100, 1000) == RegionGroundKind.Water.ordinal && coast.at(506, 104) == GroundMap.roof && coast.at(1000, 400) == RegionGroundKind.Roadway.ordinal)

      assert(fromCells.isOpenSea(WorldCell(-1, 0, 4000)) && !fromCells.isOpenSea(WorldCell(0, 0, 4000)))
      assert(!fromCells.isOpenSea(WorldCell(-1, 0, 8000)), "it goes on beyond the place, where nothing is known")
    }
  }

  test("a larger place around the same middle has the cells of the smaller one and cuts the others alone") {
    withCache { cache =>
      fill(RegionStore.of(place(3000), cache))
      val before = place(3000).cells.cells
      val larger = RegionStore.of(place(9000), cache)
      assert(larger.missing.length == larger.place.cells.cells.length - before.length)
      fill(larger)
      val again = RegionStore.of(place(9000), cache)
      assert(again.missing.isEmpty && again.place.cells.cells.forall(cell => again.features(cell) != null))
      assert(again.features(WorldCell(3, 0, RegionCell.side)).nn.areas.count(_.isBuilding) > 0 && again.features(WorldCell(1, 0, RegionCell.side)).nn.areas.count(_.isBuilding) > 0)
      assert(again.features(WorldCell(300, 0, RegionCell.side)) == null)
    }
  }

  test("two that were opened before either was filled lose no cell of each other") {
    withCache { cache =>
      val (small, large) = (RegionStore.of(place(3000), cache), RegionStore.of(place(9000), cache))
      fill(small)
      fill(large)
      val (other, late) = (RegionStore.of(place(9000), cache), RegionStore.of(place(12_000), cache))
      assert(other.missing.isEmpty && other.place.cells.cells.forall(other.features(_) != null))
      val threads = for (_ <- ArraySeq(1, 2)) yield Thread.ofVirtual().nn.start(() => fill(RegionStore.of(place(12_000), cache)))
      threads.foreach(_.nn.join())
      late.alone(())
      assert(late.missing.isEmpty && late.place.cells.cells.forall(late.features(_) != null))
    }
  }
}
