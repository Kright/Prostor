package me.kright.prostor.engine.camera

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{FrameInput, MouseHold}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

/** A camera without a body and without a roll. W and S fly along the look, A and D to the sides, E and Q up and down, Shift ten times
 * faster; the right button of the mouse turns, the wheel changes the speed.
 *
 * @param yaw        radians to the right of +z
 * @param pitch      radians up
 * @param speed      m/s
 * @param holdsMouse the mouse turns without a button while a [[MouseHold]] has it */
final class FlyingCamera(var position: Pga3dPoint, var yaw: Double = 0, var pitch: Double = 0, var speed: Double = 10, holdsMouse: Boolean = false) {
  /** a move over 1000 pixels turns by 115 degrees */
  var radiansPerPixel = 0.002
  private val hold = new MouseHold
  private var moved = Pga3dVector.zero

  /** m/s of the last [[fly]], for the `forecast` of a `Viewpoint` */
  def velocity: Pga3dVector = moved

  def forward: Pga3dVector = Placement.turn(yaw, pitch).axisZ

  /** whether it turns without a button now: false for one without `holdsMouse`, after Esc and while a panel is open */
  def hasMouse: Boolean = hold.isHeld

  /** level */
  def right: Pga3dVector = -Placement.turn(yaw).axisX

  def pose: Pga3dMotor = Placement.at(position.x, position.y, position.z, yaw, pitch = pitch).pose

  def lookAt(place: Pga3dPoint): Unit = {
    val angles = Placement.anglesOf(place - position)
    yaw = angles.yaw
    pitch = limited(angles.pitch)
  }

  /** Once a frame, in place of [[fly]] for a camera that is carried by something: it turns and stays where it is. */
  def turn(input: FrameInput): Unit = {
    val turns = (holdsMouse && hold.read(input)) || (!input.areKeysTaken && input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_RIGHT))
    input.capturesMouse = turns
    if (turns) {
      yaw = Math.IEEEremainder(yaw + input.dx * radiansPerPixel, 2 * Math.PI)
      pitch = limited(pitch - input.dy * radiansPerPixel)
    }
  }

  /** once a frame
   *
   * @param dt seconds since the frame before */
  def fly(input: FrameInput, dt: Double): Unit = {
    turn(input)
    speed = Math.clamp(speed * Math.pow(2, input.wheel / FlyingCamera.stepsToDouble), FlyingCamera.slowest, FlyingCamera.fastest)

    val way = forward * input.axis(GLFW_KEY_W, GLFW_KEY_S) + right * input.axis(GLFW_KEY_D, GLFW_KEY_A) + Pga3dVector(0, input.axis(GLFW_KEY_E, GLFW_KEY_Q), 0)
    // two keys at once are no faster than one
    moved = way * (speed * (if (input.isShiftDown) 10 else 1) / Math.max(1.0, way.norm))
    position = position + moved * dt
  }

  /** straight up the look and `right` would leave no way to tell where the top of the picture is */
  private def limited(angle: Double): Double = Math.clamp(angle, -FlyingCamera.steepest, FlyingCamera.steepest)
}


private object FlyingCamera {
  private inline val stepsToDouble = 4.0
  private inline val slowest = 0.1
  private inline val fastest = 10000.0
  /** straight up and down but for what nobody sees */
  private inline val steepest = Math.PI / 2 - 1e-6
}
