package me.kright.prostor.bench.world

import me.kright.prostor.bench.given
import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.loading.{PartFile, StreamedPart, WorldPart}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** As a program does it by the `WorldStreamer` of the engine. */
final class TilesStreamed(app: ProstorApp, map: WorldMap, folder: WorldFolder) extends WorldHolder {
  private val world = app.world
  private val post = folder.fileOf(WorldKit.post)
  private val failed = ArrayBuffer[String]()
  private val parts = mutable.HashMap[WorldTile, StreamedPart]()

  for (tile <- map.tiles) {
    val stands = (tile.stands :+ tile.posts).map(stands => PartFile(folder.fileOf(stands.model), stands.places))
    parts(tile) = world.add(WorldPart(tile.name, tile.box, PartFile(folder.fileOf(tile.name), tile.place) +: stands *))
  }
  world.onFailure((part, why) => failed += s"$part: ${TilesByHand.rootOf(why)}")

  override def follow(viewpoint: Viewpoint): Unit = {
    world.follow(viewpoint)
    for (part <- world.arrived; posts <- part.nodesOf(post)) app.lights.add(WorldKit.lamp, posts, WorldKit.lens)
  }

  override def isThere(tile: WorldTile): Boolean = parts(tile).isThere

  override def isSettled: Boolean = world.isSettled

  override def failures: ArraySeq[String] = ArraySeq.from(failed)
}
