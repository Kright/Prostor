package me.kright.prostor.engine

/** A press of a button of the mouse that somebody has answered to: until it goes up nobody else sees it. */
private[engine] final class ButtonTaken(button: Int) {
  private var isTaken = false

  /** whether it is still down */
  def isDown: Boolean = isTaken

  def take(input: FrameInput): Unit = {
    isTaken = true
    read(input)
  }

  /** once a frame, before the button is asked for */
  def read(input: FrameInput): Unit = {
    isTaken &&= input.mouseButtons.isDown(button)
    if (isTaken) input.mouseButtons.forget(button)
  }
}
