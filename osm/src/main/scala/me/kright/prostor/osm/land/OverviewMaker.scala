package me.kright.prostor.osm.land

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.source.*
import me.kright.prostor.osm.*
import me.kright.prostor.region.*

import java.nio.file.Files
import scala.collection.immutable.ArraySeq

/** Makes an overview of the land around a place, once. */
private[osm] object OverviewMaker {
  /** metres on each side of the cells */
  val reach: Double = 10_000

  /** what lies around, and how high: out of files, or made and kept in them */
  def landAround(store: RegionStore, server: MapServer, told: String => Unit): (land: LandFeatures, heights: GridHeights) = {
    val cells = store.place.cells
    val file = store.folder.resolve(s"${cells.firstX},${cells.firstZ} ${cells.lastX},${cells.lastZ}.${FeatureFile.version}.land")
    if (!Files.exists(file)) {
      told("the land around")
      FeatureFile.write(LandFeatures.of(new LandSources(store, server, told).land), file)
    }
    val land = LandFeatures.read(FeatureFile.read(file))
    (land = land, heights = farHeights(store, land.waters, server))
  }

  /** @param heights of the place itself */
  def overviewOf(place: Place, heights: RegionHeights, around: (land: LandFeatures, heights: GridHeights)): RegionOverview = {
    val (cells, land) = (place.cells, around.land)
    new RegionOverview(cells, reach, new JoinedHeights(cells, heights, around.heights), land.areas, land.waters, land.roads, land.rivers, LandHomes.between(cells, land.homes))
  }

  private def farHeights(store: RegionStore, waters: ArraySeq[OverviewWater], server: MapServer): GridHeights = {
    val (cells, frame, file) = (store.place.cells, store.place.frame, store.fileOf(store.place.cells, s"${RegionHeights.version}.land.heights"))
    if (Files.exists(file)) HeightsFile.read(file) else {
      val tiles = tilesOf(store, server)
      val beds = waters.iterator.map(water => RegionWater(0, water.shape, water.kind))
      val heights = RegionHeights.of(cells.wider(Math.ceil(reach / RegionCell.side).toInt), at => tiles.height(frame.toEarth(at)), beds, step = Math.max(40, sideOf(cells) / 600))
      HeightsFile.write(heights, file)
      heights
    }
  }

  /** of the place and the land around */
  def tilesOf(store: RegionStore, server: MapServer): TerrainTiles =
    new TerrainTiles(server, store.cache.resolve("terrain"), zoom = if (sideOf(store.place.cells) <= 30_000) 12 else 11)

  private def sideOf(cells: CellRange): Double = Math.max(cells.columns, cells.rows) * RegionCell.side + 2 * reach
}
