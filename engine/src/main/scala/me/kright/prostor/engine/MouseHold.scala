package me.kright.prostor.engine

import org.lwjgl.glfw.GLFW.{GLFW_KEY_ESCAPE, GLFW_MOUSE_BUTTON_LEFT}

/** The mouse of a game that turns by it all the time. It is taken when a window has the focus and the pointer is over it; Esc and a loss of the focus let it go, and then
 * a click into the picture takes it again: that click is not in the input. While `input.needsPointer` it is free, and comes back by itself if it was held before. */
final class MouseHold {
  private var held, isLetGo, hadFocus = false
  private val click = new ButtonTaken(GLFW_MOUSE_BUTTON_LEFT)

  /** whether the moves of the mouse were the game's in the last [[read]]: to tell the user of the click when they are not */
  def isHeld: Boolean = held

  /** once a frame, before the buttons are asked for
   *
   * @return [[isHeld]] */
  def read(input: FrameInput): Boolean = {
    if (hadFocus && !input.isFocused) isLetGo = true
    hadFocus = input.isFocused
    click.read(input)
    if (!input.needsPointer) {
      if (input.wasPressed(GLFW_KEY_ESCAPE)) isLetGo = true
      if (isLetGo && input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT)) {
        isLetGo = false
        click.take(input)
      }
    }

    held = input.isFocused && !isLetGo && !input.needsPointer && (held || input.isMouseInside)
    input.capturesMouse = held
    held
  }
}
