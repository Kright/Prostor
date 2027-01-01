package me.kright.prostor.scenery.green

import me.kright.prostor.region.GroundPoint


/** @param shape which of those of its kind
 * @param isTold by the map, else it is a guess */
final case class StandingTree(tree: CityTree, shape: Int, place: GroundPoint, yaw: Double, scale: Double, isTold: Boolean = false) {
  def crownRadius: Double = tree.kind.crownRadius * scale

  def height: Double = tree.kind.height * scale
}
