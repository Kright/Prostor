package me.kright.prostor.engine.layout

import me.kright.prostor.engine.given
import me.kright.prostor.scenefile.LayoutThing
import me.kright.prostor.light.PlacedLamp
import me.kright.prostor.scene.{Scene, SceneNode}

import scala.collection.immutable.ArraySeq

/** A thing of a [[StandingLayout]].
 *
 * @param thing as it was shown last
 * @param node  stays while the thing is there, whatever stands under it */
private[engine] final class StandingThing(var thing: LayoutThing, val node: SceneNode, scene: Scene) {
  /** its model, or what stands in for it */
  private var body: SceneNode | Null = null
  private var placed: ArraySeq[PlacedLamp] = ArraySeq.empty

  /** @param isWhole false: something is still to come in the place of `next` */
  def dress(next: SceneNode | Null, isWhole: Boolean): Unit = {
    val before = body
    if (before != null) scene.remove(before)
    body = next
    node.isAwaited = !isWhole
  }

  def strip(): Unit = {
    dress(null, isWhole = true)
    light(_ => ArraySeq.empty)
  }

  /** in place of those before */
  def light(add: SceneNode => ArraySeq[PlacedLamp]): Unit = {
    placed.foreach(_.close())
    placed = add(node)
  }

  /** those of its model, or the one that it is */
  def lamps: ArraySeq[PlacedLamp] = placed
}
