package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.sounds.Gamepad
import org.lwjgl.glfw.GLFW.*

/** A free camera by a gamepad: the left stick flies it along the look and aside, the right one turns it, the shoulders are down and up, the right trigger is up to ten times faster. */
final class CameraSticks(pad: Gamepad) {
  /** right and left of the cross, as `]` and `[` */
  def hours: Double = pressed(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT) - pressed(GLFW_GAMEPAD_BUTTON_DPAD_LEFT)

  def move(camera: FlyingCamera, dt: Double): Unit = if (pad.isConnected) {
    camera.yaw = Math.IEEEremainder(camera.yaw + pad.axis(GLFW_GAMEPAD_AXIS_RIGHT_X) * CameraSticks.turn * dt, 2 * Math.PI)
    camera.pitch = Math.clamp(camera.pitch - pad.axis(GLFW_GAMEPAD_AXIS_RIGHT_Y) * CameraSticks.turn * dt, -CameraSticks.steepest, CameraSticks.steepest)

    // a trigger rests at -1
    val faster = Math.pow(10, 0.5 + 0.5 * pad.state.axes(GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER))
    val way = camera.right * pad.axis(GLFW_GAMEPAD_AXIS_LEFT_X) - camera.forward * pad.axis(GLFW_GAMEPAD_AXIS_LEFT_Y) +
      Pga3dVector(0, pressed(GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER) - pressed(GLFW_GAMEPAD_BUTTON_LEFT_BUMPER), 0)
    camera.position = camera.position + way * (camera.speed * faster * dt)
  }

  private def pressed(button: Int): Double = if (pad.isDown(button)) 1 else 0
}


private object CameraSticks {
  /** radians a second */
  private inline val turn = 2.0
  private inline val steepest = 1.55
}
