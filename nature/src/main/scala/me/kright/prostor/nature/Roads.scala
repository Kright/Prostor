package me.kright.prostor.nature

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{Model, Node}
import me.kright.prostor.nature.road.{BridgeModel, DeckMaterial, DeckMaterials}
import me.kright.prostor.scene.MaterialType

import scala.collection.immutable.ArraySeq

/** What of the roads of a [[Land]] the ground cannot show: the bridges with their rails and piers. The app has to know their material: `types = Roads.types`. It stands still, so it has no turn in a frame. Closed with the app.
 *
 * @param ground whose pictures and `look`, as it is now, the decks go on with */
final class Roads(app: ProstorApp, ground: Ground) extends AutoCloseable {
  private val loaded: LoadedModel | Null = {
    val drawn = ground.land.bridges.filter(_.bridge.isDrawn)
    val look = ground.look
    if (drawn.isEmpty) null else app.build("bridges") {
      val materials = new DeckMaterials(look, ground.pictures)
      Model(Node("bridges", children = drawn.zipWithIndex.map((bridge, i) => new BridgeModel(s"bridge $i", bridge, materials).node)))
    }
  }
  app.scope(this)

  /** whether they stand there */
  def isReady: Boolean = loaded == null || loaded.isLoaded

  override def close(): Unit = if (loaded != null) loaded.close()
}


object Roads {
  private given CanEqual[LoadedModel | Null, Null] = CanEqual.derived

  val types: ArraySeq[MaterialType[?]] = ArraySeq(DeckMaterial.materialType)
}
