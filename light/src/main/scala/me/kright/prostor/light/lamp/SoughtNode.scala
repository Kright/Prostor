package me.kright.prostor.light.lamp

import me.kright.prostor.light.given
import me.kright.prostor.scene.SceneNode

import scala.collection.immutable.ArraySeq

/** A node that a program has named, under one that is in the scene already: the model it is of may still be read. */
private[light] final class SoughtNode(val root: SceneNode, name: String | Null) {
  private var found: SceneNode | Null = if (name == null) root else null
  private var seen: ArraySeq[SceneNode] | Null = null

  /** Looks for it when something has come under the root.
   *
   * @return null while it may yet come; it throws, with the names there are, if it will not */
  def find(): SceneNode | Null = {
    val last = found
    // a model may be removed and another come in its place
    if (last != null && !last.isInScene && name != null) {
      found = null
      seen = null
    }
    if (found == null && (root.children ne seen)) {
      seen = root.children
      try found = root.node(name.nn)
      catch { case missing: NoSuchElementException => if (!root.isAwaited) throw missing }
    }
    found
  }

  override def toString: String = if (found != null) found.toString else if (name == null) root.toString else s"$root/$name"
}
