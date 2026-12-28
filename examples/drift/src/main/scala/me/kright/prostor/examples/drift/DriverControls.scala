package me.kright.prostor.examples.drift

import me.kright.prostor.engine.FrameInput
import me.kright.prostor.examples.sounds.Gamepad
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** What a driver asks for: the engine and the brakes, 0 to 1, the steering wheel, -1 is all of it to the left and 1 to the right, the rear wheels locked, the clutch pressed, so that the engine turns alone. */
final case class DriverControls(throttle: Double, brake: Double, right: Double, isLocked: Boolean, isClutched: Boolean = false) derives CanEqual {
  /** by more than a thumb at rest does */
  def isFarFrom(other: DriverControls): Boolean =
    isLocked != other.isLocked || isClutched != other.isClutched || Math.max(Math.abs(throttle - other.throttle), Math.max(Math.abs(brake - other.brake), Math.abs(right - other.right))) > 0.04
}


object DriverControls {
  val none: DriverControls = DriverControls(0, 0, 0, isLocked = false)
  /** the keys that drive */
  val keys: ArraySeq[Int] = ArraySeq(GLFW_KEY_W, GLFW_KEY_A, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_SPACE, GLFW_KEY_LEFT_SHIFT, GLFW_KEY_RIGHT_SHIFT)

  /** @return null while none of [[keys]] is down */
  def byKeys(input: FrameInput): DriverControls | Null = {
    def pressed(key: Int): Double = if (input.isDown(key)) 1 else 0

    if (!keys.exists(input.isDown)) null
    else DriverControls(throttle = pressed(GLFW_KEY_W), brake = pressed(GLFW_KEY_S), right = pressed(GLFW_KEY_D) - pressed(GLFW_KEY_A), isLocked = input.isDown(GLFW_KEY_SPACE),
      isClutched = input.isDown(GLFW_KEY_LEFT_SHIFT) || input.isDown(GLFW_KEY_RIGHT_SHIFT))
  }

  /** @return null while it is at rest */
  def byPad(pad: Gamepad, isLocked: Boolean): DriverControls | Null = {
    val asked = DriverControls(
      throttle = pad.trigger(GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER),
      brake = pad.trigger(GLFW_GAMEPAD_AXIS_LEFT_TRIGGER),
      right = pad.axis(GLFW_GAMEPAD_AXIS_LEFT_X),
      isLocked = isLocked,
      isClutched = pad.isDown(GLFW_GAMEPAD_BUTTON_LEFT_BUMPER))
    if (asked == none) null else asked
  }
}
