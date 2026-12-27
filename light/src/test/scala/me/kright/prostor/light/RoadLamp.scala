package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneNode

/** @param start of the node of its lens
 *  @param speed metres a frame along the road */
final class RoadLamp(val lamp: Lamp, val start: Placement, val node: SceneNode, val speed: Double) {
  def place(frame: Int): Placement = Placement(Pga3dTranslator.addVector(Pga3dVector(0, 0, speed * frame)).toMotor) * start
}
