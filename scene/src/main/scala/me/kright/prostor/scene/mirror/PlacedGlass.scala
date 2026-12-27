package me.kright.prostor.scene.mirror

import me.kright.prostor.scene.{MirrorShape, SceneNode, ScenePart}

/** A mirror in the world of one frame.
 *
 * @param number of the object among those of `part` */
private[scene] final class PlacedGlass(val shape: MirrorShape, part: ScenePart, number: Int) {
  def node: SceneNode = part.node

  /** the answer of [[MirrorChoice]], kept from frame to frame */
  def isByCamera: Boolean = part.byCamera.nn.get(number)

  def isByCamera_=(isByCamera: Boolean): Unit = part.byCamera.nn.set(number, isByCamera)
}
