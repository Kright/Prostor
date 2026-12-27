package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint

/** A thing that a [[ScenePick]] has found.
 *
 * @param part   its mesh and material, in [[node]]
 * @param stand  which of the places that the root was added at
 * @param place  in the world, where it is seen the nearest to the pixel that was asked about
 * @param pixels from that pixel, 0 in it */
final case class SceneHit(part: ScenePart, stand: Int, place: Pga3dPoint, pixels: Double) derives CanEqual {
  def node: SceneNode = part.node
}
