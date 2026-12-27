package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** Presses the keys of who drives along the street of [[Town]], in the right lane. */
final class TownDriver(input: FrameInput, speed: Double) {
  private val lane = Placement.at(-1.9, 0, 0)
  /** a metre from one to the next */
  private val way: ArraySeq[Placement] = Town.pieces.flatMap(piece => ArraySeq.range(0, piece.length.toInt).map(along => piece.at(along) * lane))
  private var reached = 0

  /** along the street */
  def metres: Int = reached

  def isThere: Boolean = reached == way.size - 1

  def step(car: Pga3dMotor, velocity: Pga3dVector): Unit = {
    def distance(i: Int): Double = (way(i).pose.origin - car.origin).norm

    while (!isThere && distance(reached + 1) < Math.max(distance(reached), 3)) reached += 1
    val toRight = Placement.anglesOf(car.reverseSandwich(way(Math.min(reached + 6, way.size - 1)).pose.origin - car.origin)).yaw
    input.keys.set(GLFW_KEY_W, isDown = velocity.norm < speed && Math.abs(toRight) < 0.15)
    input.keys.set(GLFW_KEY_S, isDown = velocity.norm > speed + 2)
    input.keys.set(GLFW_KEY_D, isDown = toRight > 0.05)
    input.keys.set(GLFW_KEY_A, isDown = toRight < -0.05)
  }
}
