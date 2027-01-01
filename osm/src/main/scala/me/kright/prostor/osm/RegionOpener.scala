package me.kright.prostor.osm

import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.land.{LandFeatures, OverviewMaker}
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import java.util.concurrent.CompletableFuture
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Makes a place on the disk ready: what is there already is taken, and the rest is fetched, cut and reckoned once. */
private[osm] final class RegionOpener(store: RegionStore, server: MapServer, told: String => Unit) {
  private val place = store.place
  private val cells = place.cells

  /** @param isAnew the map of today is wanted, and the folder of the cells is known to nobody else: it is not there if that fails */
  def open(isAnew: Boolean = false): OsmRegion = {
    if (store.missing.nonEmpty) try {
      if (isAnew) fill(isAnew) else store.alone(if (store.missing.nonEmpty) fill(isAnew))
    } catch {
      case e: NoNetException => throw new OsmException(s"${e.getMessage}$placesWithoutNet", e)
    }
    // it has a server and an extract of its own to wait for
    val around = CompletableFuture.supplyAsync(() => landAround, task => Thread.ofPlatform().nn.daemon().nn.start(task))
    val ground = heights
    val maps = store.fileOf(cells, s"${CellReader.version}-${GroundMap.version}.maps")
    val (bridges, usualWalls) = (decks(ground), walls)
    writeMaps(new OsmRegion(place, store, ground), new BlockFolder(maps))
    val land = around.join()
    new OsmRegion(place, store, ground, bridges, usualWalls, maps, if (land == null) null else OverviewMaker.overviewOf(place, ground, land))
  }

  private def fill(isAnew: Boolean): Unit =
    Using.resource(new SideBySide(SideBySide.usualThreads)) { workers =>
      val file = place.file
      val source = if (file != null) MapSource.ofFile(file, place) else new MapSources(store.cache, server, told).fetch(place, isAnew)
      told(s"the map of ${source.day}, ${source.name}")
      val piece = source.read(MapSources.boxesOf(place), place.frame, workers, told)
      if (file != null && piece.nodes.ids.isEmpty) throw new OsmException(s"${file.getFileName} has nothing at ${place.name}")
      val broken = new PieceCutter(piece, workers, isOpenSea = piece.isEmptyIn(cells) && isDeep, told).cut(store.missing, store.write)
      store.keep(source)
      if (broken.nonEmpty) told(s"${broken.size} broken things of the map are left out")
    }

  private def placesWithoutNet: String = {
    val sources = new MapSources(store.cache, server, _ => ())
    val here = Places.all.filter(place => RegionStore.of(place, store.cache).missing.isEmpty || sources.here(place) != null)
    if (here.isEmpty) "" else s" These are on the disk already and open: ${here.map(_.name.capitalize).mkString(", ")}"
  }

  /** null if no server answers: the next opening asks again */
  private def landAround: (land: LandFeatures, heights: GridHeights) | Null =
    try OverviewMaker.landAround(store, server, told) catch {
      case e: OsmException =>
        told(s"nothing is known of the land around: ${e.getMessage}")
        null
    }

  /** Of a place without a thing on the map: the data have the floor of the sea, and 0 where they know none. */
  private def isDeep: Boolean = {
    val (bed, steps) = (terrain, 0 to 4)
    try {
      val depths = for (i <- steps; k <- steps) yield bed(GroundPoint(cells.west + (cells.east - cells.west) * i / 4, cells.north + (cells.south - cells.north) * k / 4))
      depths.max <= 0 && (depths.min < -5 || depths.min == 0)
    } catch {
      case _: OsmException => false
    }
  }

  private def terrain: GroundPoint => Double = {
    val (tiles, frame) = (TerrainTiles.of(place, store.cache, server), place.frame)
    at => tiles.height(frame.toEarth(at))
  }

  private def heights: RegionHeights = {
    val (inOne, inTiles) = (store.fileOf(cells, s"${RegionHeights.version}.heights"), store.fileOf(cells, s"${RegionHeights.version}.tiles"))

    def waters(near: CellRange): ArraySeq[RegionWater] = {
      val own = cells.common(near)
      if (own == null) ArraySeq.empty else for (iz <- ArraySeq.from(own.firstZ to own.lastZ); ix <- own.firstX to own.lastX; cell = WorldCell(ix, iz, own.side); water <- CellReader.watersOf(cell, store.features(cell).nn)) yield water
    }

    val step = RegionHeights.usualStep(cells)
    val isLarge = Math.max(cells.columns, cells.rows) * cells.side + 2 * RegionHeights.margin >= TiledHeights.mostInOne * step
    try {
      if (!Files.exists(if (isLarge) inTiles else inOne)) {
        told("heights of the ground")
        val maker = new HeightsMaker(cells, terrain, waters, step)
        if (isLarge) TiledHeights.write(maker, inTiles) else HeightsFile.write(maker.all, inOne)
      }
      if (isLarge) TiledHeights.read(inTiles) else HeightsFile.read(inOne)
    } catch {
      case e: OsmException =>
        told(s"no heights, the ground is level: ${e.getMessage}")
        RegionHeights.level(0, -1)
    }
  }

  private def decks(ground: RegionHeights): WorldCell => BridgeDecks = {
    val folder = new BlockFolder(store.fileOf(cells, s"${CellReader.version}-${RegionHeights.version}-${BridgeDecks.version}.bridges"))
    folder.fill { beside =>
      told("bridges")
      val found = Using.resource(new SideBySide(SideBySide.usualThreads)) { workers =>
        new BridgeMaker(cells.cells.filterNot(store.isOpenSea), cell => CellReader.waysOf(cell, store.features(cell).nn, ground), ground, workers).result
      }
      for ((block, decks) <- found) DecksFile.write(decks, beside.fileOf(block))
    }
    folder.ofCells(cells, BridgeDecks.none)(DecksFile.read)
  }

  /** by the houses of blocks around, for one alone may have a few told heights or none */
  private def walls: WorldCell => UsualWalls = {
    val folder = new BlockFolder(store.fileOf(cells, s"${UsualWalls.version}.walls"))
    folder.fill { beside =>
      val blocks = CellBlock.around(cells)
      val houses = Using.resource(new SideBySide(SideBySide.usualThreads))(_.map(blocks.length) { i =>
        for (cell <- blocks(i).cells(cells) if !store.isOpenSea(cell); area <- store.features(cell).nn.areas if area.isBuilding && !area.isPart && RegionCell.at(area.shape.middle) == cell) yield ToldHouse.of(area)
      })
      val ofBlock = blocks.zip(houses).toMap
      for (block <- blocks if ofBlock(block).nonEmpty) {
        val around = for (iz <- -UsualWalls.reach to UsualWalls.reach; ix <- -UsualWalls.reach to UsualWalls.reach; house <- ofBlock.getOrElse(CellBlock(block.ix + ix, block.iz + iz), ArraySeq.empty[ToldHouse | Null])) yield house
        UsualWalls.of(around.collect { case house: ToldHouse => house }.to(ArraySeq), around.length).write(beside.fileOf(block))
      }
    }
    folder.ofCells(cells, UsualWalls.none)(UsualWalls.read)
  }

  /** a file for each block that has more than the sea */
  private def writeMaps(region: OsmRegion, maps: BlockFolder): Unit = maps.fill { beside =>
    told("the map as it is seen from afar")
    val blocks = CellBlock.around(cells).filterNot(_.cells(cells).forall(region.isOpenSea))
    Using.resource(new SideBySide(SideBySide.usualThreads))(_.map(blocks.length) { i =>
      GroundMapFile.write(region.groundMap(WorldCell(blocks(i).ix, blocks(i).iz, GroundMap.side), GroundMap.most), beside.fileOf(blocks(i)))
    })
  }
}
