package me.kright.prostor.bench.world

import me.kright.prostor.bench.given
import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.scene.SceneNode

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Whole models, as a program does it without a streamer: a tile nearer than `radius` is loaded, one farther than 1.25 of it is closed.
 *
 * @param radius metres */
final class TilesByHand(app: ProstorApp, map: WorldMap, folder: WorldFolder, radius: Double) extends WorldHolder {
  /** a model is loaded to stand somewhere: hidden, till it is taken for the tiles */
  private val kit = (WorldKit.trees :+ WorldKit.post).map { name =>
    val loaded = app.load(folder.fileOf(name))
    app.scene.show(loaded.root, isShown = false)
    name -> loaded
  }.toMap
  private val held = mutable.HashMap[WorldTile, HeldTile]()
  private val failed = ArrayBuffer[String]()

  override def follow(viewpoint: Viewpoint): Unit = if (kit.values.forall(_.isLoaded)) for (tile <- map.tiles) {
    val distance = tile.distanceTo(viewpoint.position)
    val known = held.getOrElse(tile, null)
    if (known == null) {
      if (distance < radius) held(tile) = new HeldTile(app.load(folder.fileOf(tile.name), FlatArray.from(ArraySeq(tile.place))).onFailure(why => failed += s"$tile: ${TilesByHand.rootOf(why)}"))
    }
    else if (distance > 1.25 * radius) {
      known.model.close()
      known.stands.foreach(app.scene.remove)
      held.remove(tile)
    }
    else if (known.model.isLoaded && known.stands.isEmpty) stand(tile, known)
  }

  override def isThere(tile: WorldTile): Boolean = {
    val known = held.getOrElse(tile, null)
    known != null && known.model.isLoaded
  }

  override def isSettled: Boolean = kit.values.forall(_.isLoaded) && held.values.forall(tile => tile.model.isLoaded || tile.model.failure != null)

  override def failures: ArraySeq[String] = ArraySeq.from(failed)

  private def stand(tile: WorldTile, known: HeldTile): Unit = {
    for (stands <- tile.stands) known.stands += app.scene.add(kit(stands.model).model.nn, stands.places)
    if (tile.posts.places.size > 0) {
      val posts = app.scene.add(kit(tile.posts.model).model.nn, tile.posts.places)
      app.lights.add(WorldKit.lamp, posts, WorldKit.lens)
      known.stands += posts
    }
  }
}


private object TilesByHand {
  def rootOf(why: Throwable): String = {
    var cause = why
    while (cause.getCause != null) cause = cause.getCause.nn
    String.valueOf(cause.getMessage).linesIterator.nextOption().getOrElse("").take(200)
  }
}


private final class HeldTile(val model: LoadedModel) {
  val stands: ArrayBuffer[SceneNode] = ArrayBuffer[SceneNode]()
}
