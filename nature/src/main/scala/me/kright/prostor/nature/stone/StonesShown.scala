package me.kright.prostor.nature.stone

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.scatter.ScatterField
import me.kright.prostor.nature.{GroundLook, GroundWindows}
import me.kright.prostor.scene.SceneModel

/** Stones of one look as they are drawn. */
private[nature] final class StonesShown(app: ProstorApp, plan: StonesPlan, ground: GroundWindows | Null) extends AutoCloseable {
  private val field = new ScatterField(app, plan.layer, StoneShape.all.size)
  private val loaded = StoneShape.all.map(load)
  private var models: Array[SceneModel] | Null = null
  private var toldRock: LinearColor | Null = null

  private def load(shape: StoneShape): LoadedModel = {
    val model = app.load(ModelSource(s"prostor-nature/stone/$shape", version = 1)(_ => StoneMaker.model(shape)))
    // it is there to be repeated
    app.scene.show(model.root, isShown = false)
    model
  }

  def follow(x: Double, z: Double): Unit = {
    if (models == null && loaded.forall(_.isLoaded)) models = loaded.map(_.model.nn).toArray
    val ready = models
    if (ready != null) {
      val rock = GroundLook.ownOr(plan.look.rock, (if (ground != null) ground.look else GroundLook.usual).rock)
      if (toldRock == null || toldRock.nn != rock) {
        toldRock = rock
        ready.foreach(tell(_, rock))
      }
      field.follow(ready, x, z)
    }
  }

  private def tell(model: SceneModel, rock: LinearColor): Unit = {
    val parameters = model.parameters("stone", StoneMaterial.materialType)
    app.scene.change(parameters, parameters.value.copy(eye = field.address, ground = field.addressOf(ground), rock = rock, isThinned = 1, moss = plan.look.moss, isShaded = if (ground == null) 0 else 1))
  }

  def isReady: Boolean = models != null && field.isReady

  override def close(): Unit = {
    field.close()
    loaded.foreach(_.close())
  }
}
