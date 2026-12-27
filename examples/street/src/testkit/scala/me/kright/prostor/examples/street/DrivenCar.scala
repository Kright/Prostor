package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.{FrameInput, SteppedPose}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.Scene
import org.lwjgl.glfw.GLFW.*

/** The physics of a [[CarModel]], a bicycle that does not slip. It keeps its lane and its speed; W and S change the speed, A and D take it
 * out of the lane.
 *
 * @param period of the street: after so many metres it is where it was */
final class DrivenCar(period: Double) {
  private var x = DrivenCar.lane
  private var z = 0.0
  /** radians to the right of +z */
  private var yaw = 0.0
  private var steer = 0.0
  private var speed = 12.0
  private var wanted = 12.0
  private var rolled = 0.0
  private var rolledInStep = 0.0
  private val body = new SteppedPose(place)

  def isBraking: Boolean = speed > wanted + 0.1

  def step(input: FrameInput, dt: Double): Unit = {
    def axis(plus: Int, minus: Int): Double = (if (input.isDown(plus)) 1.0 else 0.0) - (if (input.isDown(minus)) 1.0 else 0.0)

    wanted = Math.clamp(wanted + 15 * axis(GLFW_KEY_W, GLFW_KEY_S) * dt, 0.0, 40.0)
    speed += Math.clamp(wanted - speed, -9 * dt, 4 * dt)
    val byHand = axis(GLFW_KEY_D, GLFW_KEY_A)
    val toSteer = if (byHand != 0) 0.35 * byHand else Math.clamp(0.06 * (x - DrivenCar.lane) - 0.9 * yaw, -0.5, 0.5)
    steer += Math.clamp(toSteer - steer, -1.5 * dt, 1.5 * dt)

    yaw += speed * Math.tan(steer) / CarModel.wheelBase * dt
    x -= Math.sin(yaw) * speed * dt
    z += Math.cos(yaw) * speed * dt
    rolledInStep = speed * dt / CarModel.wheelRadius
    rolled += rolledInStep

    if (z < period) body.step(place)
    else {
      z -= period
      body.jump(place)
    }
  }

  /** @param share between the last two steps */
  def pose(share: Double): Pga3dMotor = body.at(share)

  /** the eyes of who drives it */
  def seat(share: Double): Pga3dMotor = CarModel.seat(pose(share))

  def show(scene: Scene, model: LoadedModel, share: Double): Unit = {
    CarModel.show(scene, model, pose(share), steer, rolled - (1 - share) * rolledInStep)
  }

  private def place: Pga3dMotor = Placement.at(x, 0, z, yaw).pose
}


object DrivenCar {
  /** the right one: x is to the left */
  val lane = -1.9
}
