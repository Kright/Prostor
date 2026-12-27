package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.bench.world.*
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.{Displays, Exposure}

import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq

/** some tiles of the world of `tools/bench world`, with small images and made in memory: its files are not needed */
object WorldScenes {
  /** the town ends and the wood begins, the road and what is on its right */
  private def isShown(tile: WorldTile): Boolean = (tile.column == 3 || tile.column == 4) && (tile.row == 23 || tile.row == 24)

  private val scene = new BenchScene("world", "tiles of the world of `tools/bench world`, 64 km from zero: houses with windows, rocks, blocks of BC5, lamps that burn by day", width = 1280, height = 800,
    environment = _ => BenchSky(height = 0.35, aside = 1.0))((app, models) => {
    val map = new WorldMap(seed = 1)
    val shared = new SharedMaterials(side = 128, compress = true, ForkJoinPool.commonPool)(using models.arena)
    val tiles = new TileModels(map, shared, side = 128)
    val shown = map.tiles.filter(isShown)
    for (tile <- shown) app.build(tile.name, FlatArray.from(ArraySeq(tile.place)))(tiles(tile))
    val kit = WorldKit.models(using models.arena).map(made => made.name -> made.model).toMap
    for (tile <- shown; stands <- tile.stands :+ tile.posts if stands.places.size > 0) {
      val loaded = app.build(stands.model, stands.places)(kit(stands.model))
      if (stands eq tile.posts) app.lights.add(WorldKit.lamp, loaded.root, WorldKit.lens)
    }
    app.exposure = Exposure.ofEv100(13)
    val run = WorldRun.named("drive")
    // 130 m before the last house
    val view = app.look(run.pose(map, (24 * WorldMap.side - 130 - 2000) / 80), Displays.single(fovY = 0.9, aspect = 1.6))
    () => BenchView(view)
  })

  val all: ArraySeq[BenchScene] = ArraySeq(scene)
}
