package me.kright.prostor.nature.plant

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.nature.{GroundWindows, PlantKind, Plants, PlantsEye, Wind, WoodsPlan}
import me.kright.prostor.nature.scatter.ScatterField
import me.kright.prostor.scene.SceneModel

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** A [[WoodsPlan]] as it is drawn.
 *
 * @param grown the plants of all looks there are, which more are added to */
private[nature] final class WoodsShown(app: ProstorApp, val plan: WoodsPlan, wind: Wind, seenFrom: PlantsEye, ground: GroundWindows | Null, grown: mutable.Map[PlantKind, ArraySeq[LoadedModel]]) extends AutoCloseable {
  private val fields = plan.layers.map((kinds, layer) => new ScatterField(app, layer, modelCount = kinds.size * PlantRule.shapes))
  private val loaded = plan.layers.map((kinds, _) => kinds.flatMap(kind => grown.getOrElseUpdate(kind, ArraySeq.tabulate(PlantRule.shapes)(shape => load(kind, shape)))))
  private var models: ArraySeq[Array[SceneModel]] | Null = null

  private def load(kind: PlantKind, shape: Int): LoadedModel = {
    val model = app.load(Plants.source(kind, shape))
    // it is there to be repeated
    app.scene.show(model.root, isShown = false)
    model
  }

  def follow(x: Double, z: Double): Unit = {
    if (models == null && loaded.forall(_.forall(_.isLoaded))) models = loaded.zip(fields).map((ofLayer, field) => ofLayer.map(tell(_, field)).toArray)
    val ready = models
    if (ready != null) {
      var i = 0
      while (i < fields.length) {
        fields(i).follow(ready(i), x, z)
        i += 1
      }
    }
  }

  private def tell(plant: LoadedModel, field: ScatterField): SceneModel = {
    val model = plant.model.nn
    val parameters = model.parameters(model.model.root.parts(0).material.name, PlantMaterial.materialType)
    app.scene.change(parameters, parameters.value.copy(wind = wind.address, eye = field.address, ground = field.addressOf(ground), from = seenFrom.address, isFollowed = 1, isBlown = 1, isThinned = 1, isShaded = if (ground == null) 0 else 1))
    model
  }

  def isReady: Boolean = models != null && fields.forall(_.isReady)

  override def close(): Unit = fields.foreach(_.close())
}
