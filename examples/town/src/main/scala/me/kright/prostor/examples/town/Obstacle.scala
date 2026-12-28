package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.geom.{Pga3dEdge, Pga3dOBB}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement

/** What a car does not go through: a box with round edges. A post is one of no width.
 *
 * @param edge metres around the box */
final class Obstacle(val box: Pga3dOBB, val edge: Double = 0) {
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

  /** @return metres that one sees from a place towards another one until this is met, or all of the way */
  def sight(from: Pga3dPoint, to: Pga3dPoint): Double = {
    val way = (to - from).norm
    if ((from - center).norm > reach + way) return way

    val within = box.intersection(Pga3dEdge(from, to))
    if (within == null) way else Math.min((within.a - from).norm, (within.b - from).norm)
  }
}


object Obstacle {
  /** metres, over any car */
  private val height = 2.0

  def post(at: Placement, radius: Double): Obstacle = new Obstacle(Pga3dOBB(at.pose, Pga3dVector(0, height, 0)), radius)

  /** its middle is at a place */
  def box(at: Placement, width: Double, length: Double, height: Double = height): Obstacle = new Obstacle(Pga3dOBB(at.pose, Pga3dVector(width / 2, height, length / 2)))

  /** all that is less than `depth` behind a wall, as high as a house */
  def behind(wall: Wall, depth: Double): Obstacle = {
    val middle = wall.at(wall.length / 2, 0, -depth / 2)
    box(Placement.at(middle.x, 0, middle.z, wall.yaw), width = wall.length, length = depth, height = 12)
  }
}
