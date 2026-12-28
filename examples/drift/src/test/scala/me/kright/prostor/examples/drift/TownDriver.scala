package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** Presses the keys of who drives from place to place. */
final class TownDriver(input: FrameInput, way: ArraySeq[Pga3dPoint], speed: Double) {
  private var passed = 0

  /** of the places */
  def reached: Int = passed

  def isThere: Boolean = passed == way.size

  def step(car: Pga3dMotor, velocity: Pga3dVector): Unit = if (!isThere) {
    val toNext = way(passed) - car.origin
    if (Math.hypot(toNext.x, toNext.z) < TownDriver.near) passed += 1
    val toRight = Placement.anglesOf(car.reverseSandwich(toNext)).yaw
    val wanted = if (Math.abs(toRight) < 0.15) speed else 0.5 * speed
    input.keys.set(GLFW_KEY_W, isDown = velocity.norm < wanted && Math.abs(toRight) < 0.4)
    input.keys.set(GLFW_KEY_S, isDown = velocity.norm > wanted + 2)
    input.keys.set(GLFW_KEY_D, isDown = toRight > 0.05)
    input.keys.set(GLFW_KEY_A, isDown = toRight < -0.05)
  }
}


private object TownDriver {
  /** metres to a place that count as there */
  private inline val near = 6.0
}
