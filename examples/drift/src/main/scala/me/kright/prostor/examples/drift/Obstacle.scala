package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dOBB}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.Placement

/** What a car does not go through: a box with round edges. A post is one of no width.
 *
 * @param edge metres around the box */
final class Obstacle(box: Pga3dOBB, edge: Double) {
  private val center = box.center
  private val reach = box.halfSize.norm + edge

  /** The shortest way out for a ball, along the ground; zero if it does not touch. */
  def wayOut(ball: Pga3dPoint, radius: Double): Pga3dVector = {
    val least = radius + edge
    if ((ball - center).normSquare > (reach + radius) * (reach + radius)) return Pga3dVector.zero

    val away = ball - box.clamp(ball)
    val distance = Math.hypot(away.x, away.z)
    if (distance >= least || distance == 0) Pga3dVector.zero
    else Pga3dVector(away.x, 0, away.z) * ((least - distance) / distance)
  }
}


object Obstacle {
  /** over any car */
  private val height = 2.0

  def post(at: Placement, radius: Double): Obstacle = new Obstacle(Pga3dOBB(at.pose, Pga3dVector(0, height, 0)), radius)

  /** @param foot of what stands there */
  def house(at: Placement, foot: Pga3dAABB): Obstacle = {
    val middle = Pga3dMotor.addVector(Pga3dVector(foot.center.x, 0, foot.center.z))
    new Obstacle(Pga3dOBB(at.pose.geometric(middle), Pga3dVector(foot.halfSize.x, height, foot.halfSize.z)), edge = 0)
  }
}
