package me.kright.prostor.glfw

/** Keys of a keyboard, buttons of a mouse or of a controller, in one frame. */
final class GlfwButtons(val count: Int) {
  private val down = new Array[Boolean](count)
  private val pressed = new Array[Boolean](count)

  def isDown(button: Int): Boolean = down(button)

  /** since the frame before, though it may be up again */
  def wasPressed(button: Int): Boolean = pressed(button)

  /** as if it were up: for whoever has answered to it already */
  def forget(button: Int): Unit = {
    down(button) = false
    pressed(button) = false
  }

  /** of the next frame: what is down stays down */
  def begin(): Unit = java.util.Arrays.fill(pressed, false)

  def set(button: Int, isDown: Boolean): Unit = {
    if (isDown && !down(button)) pressed(button) = true
    down(button) = isDown
  }
}
