package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.FrameInput
import org.lwjgl.glfw.GLFW.*

/** The hands of a pilot on the keys: W and S, A and D, Q and E are the stick and the pedals, Shift and Ctrl the throttle, B the brakes, 1 and 2 the way of [[steering]].
 * A key that is held takes its own axis from the mouse and no other. */
final class Hands {
  var steering: Steering = Steering.ByMouse
  private var goal = Pga3dVector(0, 0, 1)
  private var lever = Hands.usualThrottle
  private var pitch, roll, yaw, brake = 0.0

  def throttle: Double = lever

  def throttle_=(share: Double): Unit = lever = share

  /** once a frame
   *
   * @param look of the camera: where to fly, unless the right button of the mouse is held to look around */
  def read(input: FrameInput, look: Pga3dVector, dt: Double): Unit = {
    if (input.wasPressed(GLFW_KEY_1)) steering = Steering.ByMouse
    if (input.wasPressed(GLFW_KEY_2)) steering = Steering.ByKeys
    if (!input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_RIGHT)) goal = look
    lever = Math.clamp(lever + 0.6 * dt * input.axis(GLFW_KEY_LEFT_SHIFT, GLFW_KEY_LEFT_CONTROL), 0.0, 1.0)
    pitch = input.axis(GLFW_KEY_S, GLFW_KEY_W)
    roll = input.axis(GLFW_KEY_D, GLFW_KEY_A)
    yaw = input.axis(GLFW_KEY_E, GLFW_KEY_Q)
    brake = if (input.isDown(GLFW_KEY_B)) 1 else 0
  }

  /** the plane goes on by itself */
  def letGo(): Unit = {
    pitch = 0
    roll = 0
    yaw = 0
    brake = 0
  }

  def stick(flight: Flight): Stick = {
    val own = steering match {
      case Steering.ByMouse => Pilot.stick(flight, goal, lever)
      case Steering.ByKeys => Stick(0, 0, 0, lever)
    }
    Stick(if (pitch != 0) pitch else own.pitch, if (roll != 0) roll else own.roll, if (yaw != 0) yaw else own.yaw, lever, brake)
  }
}


object Hands {
  val usualThrottle = 0.9
}
