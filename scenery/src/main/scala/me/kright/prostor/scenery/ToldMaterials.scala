package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scene.{MaterialType, SceneModel, SceneNode, SceneParameters}

import java.util.{Collections, WeakHashMap}
import scala.collection.immutable.ArraySeq

/** Tells the materials of one type what no model can have, for it is known only while an app runs or changes there: an address on the card, how dark it is. For the thread of the loop.
 *
 * @param now what the parameters are to be, by what they are */
final class ToldMaterials[P](app: ProstorApp, materialType: MaterialType[P])(now: P => P) {
  private val known = Collections.newSetFromMap(new WeakHashMap[SceneModel, java.lang.Boolean]).nn

  /** those of the models at these nodes and below them; a model that has been told is not told again */
  def tell(nodes: ArraySeq[SceneNode]): Unit = nodes.foreach(tell)

  def tell(model: SceneModel): Unit = if (known.add(model)) send(model)

  /** all models once more, for [[now]] gives something else */
  def tellAgain(): Unit = {
    known.removeIf(_.isClosed)
    known.forEach(send(_))
  }

  private def tell(node: SceneNode): Unit = {
    node.parts.foreach(part => tell(part.model))
    node.children.foreach(tell)
  }

  private def send(model: SceneModel): Unit =
    for (material <- model.materials if material.materialType eq materialType) {
      val own = material.parameters.asInstanceOf[SceneParameters[P]]
      app.scene.change(own, now(own.value))
    }
}
