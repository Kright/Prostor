package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryStack

/** the mouse over one window, in one frame; in pixels, `y` down */
final class GlfwMouse private[glfw](window: GlfwWindow) {
  val buttons: GlfwButtons = new GlfwButtons(GLFW_MOUSE_BUTTON_LAST + 1)

  private var currentX, currentY, sumX, sumY, sumWheelX, sumWheelY = 0.0
  private var inside, captured = false
  /** false until the first place after a jump: it is no move */
  private var isPlaced = false

  /** from the left edge; without bounds while the mouse is captured */
  def x: Double = currentX

  /** from the top edge */
  def y: Double = currentY

  /** the moves since the frame before */
  def dx: Double = sumX

  def dy: Double = sumY

  /** steps of the wheel since the frame before, `wheelY` is positive away from the user */
  def wheelX: Double = sumWheelX

  def wheelY: Double = sumWheelY

  def isInside: Boolean = inside

  def isCaptured: Boolean = captured

  /** hides the pointer and lets it move for ever, to turn a camera: `dx` and `dy` are those of the device then, without the acceleration of
   * the desktop where the system can */
  def isCaptured_=(value: Boolean): Unit = {
    if (value != captured) {
      window.requireOpen()
      glfwSetInputMode(window.handle, GLFW_CURSOR, if (value) GLFW_CURSOR_DISABLED else GLFW_CURSOR_NORMAL)
      if (glfwRawMouseMotionSupported()) glfwSetInputMode(window.handle, GLFW_RAW_MOUSE_MOTION, if (value) GLFW_TRUE else GLFW_FALSE)
      captured = value
      readPlace()
    }
  }

  private[glfw] def begin(): Unit = {
    buttons.begin()
    sumX = 0.0
    sumY = 0.0
    sumWheelX = 0.0
    sumWheelY = 0.0
  }

  /** in units of the desktop */
  private[glfw] def moveTo(unitX: Double, unitY: Double): Unit = {
    val newX = unitX * window.pixelsPerUnit
    val newY = unitY * window.pixelsPerUnit
    if (isPlaced) {
      sumX += newX - currentX
      sumY += newY - currentY
    }
    currentX = newX
    currentY = newY
    isPlaced = true
  }

  private[glfw] def enter(isInside: Boolean): Unit = {
    inside = isInside
    // it comes in where it likes
    if (isInside && !captured) isPlaced = false
  }

  private[glfw] def scroll(stepsX: Double, stepsY: Double): Unit = {
    sumWheelX += stepsX
    sumWheelY += stepsY
  }

  /** asks for the place, to go on from there */
  private def readPlace(): Unit = {
    val stack = MemoryStack.stackPush()
    try {
      val (unitX, unitY) = (stack.mallocDouble(1), stack.mallocDouble(1))
      glfwGetCursorPos(window.handle, unitX, unitY)
      isPlaced = false
      moveTo(unitX.get(0), unitY.get(0))
    } finally stack.close()
  }
}
