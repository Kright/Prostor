package me.kright.prostor.examples.drift

import me.kright.prostor.engine.FrameInput
import me.kright.prostor.examples.sounds.Gamepad
import org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A

/** The keys and a gamepad at one steering wheel: while both ask for something, whichever was moved last has it. */
final class DriverHands {
  private var isPadLast = false
  /** of the pad, when a key was pressed last */
  private var padThen = DriverControls.none
  private var locks = false

  /** once a frame
   *
   * @return null while nobody asks for anything */
  def controls(input: FrameInput, pad: Gamepad): DriverControls | Null = {
    // one that has been down since a menu was open does not lock
    locks = pad.isDown(GLFW_GAMEPAD_BUTTON_A) && (locks || pad.wasPressed(GLFW_GAMEPAD_BUTTON_A))
    val ofPad = DriverControls.byPad(pad, locks)
    val ofKeys = DriverControls.byKeys(input)
    val padNow = if (ofPad == null) DriverControls.none else ofPad
    if (DriverControls.keys.exists(input.wasPressed)) {
      isPadLast = false
      padThen = padNow
    }
    else if (padNow.isFarFrom(padThen)) isPadLast = true

    if (ofKeys == null || (ofPad != null && isPadLast)) ofPad else ofKeys
  }
}
