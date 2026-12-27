package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.scene.SceneNode

/** A box of a [[Lighting]] in which shadows are finer, until it is closed.
 *
 * @param box      in the space of `node`
 * @param priority those of a greater one come first, then those larger on the screen */
final class PlacedBox private[light](val node: SceneNode, val box: Pga3dAABB, val priority: Int) extends AutoCloseable {
  /** false for the common shadows, for a while: a cabin that nobody looks into */
  var isOn = true
  private var isOpen = true

  /** It is gone from the next list on; again does nothing. */
  override def close(): Unit = isOpen = false

  /** by a program, or since its node has left the scene */
  def isClosed: Boolean = !isOpen
}
