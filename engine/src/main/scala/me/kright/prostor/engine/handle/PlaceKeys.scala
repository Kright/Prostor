package me.kright.prostor.engine.handle

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.{FineMouse, FrameInput, given}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

/** The keys of a drag without a button, as they were pressed so far: G, R or S, then an axis or a plane, then a number. Each of them makes another [[HandleDrag]] from the same start.
 *
 * @param motion  that it began with
 * @param stretches S takes an axis too
 * @param ofThing whose axes the first press of X, Y or Z takes; the second takes the others, the third none */
private[engine] final class PlaceKeys(start: Placement, ofThing: Boolean, stretches: Boolean, view: HandleView, mouse: FineMouse, private var motion: PlaceMotion) {
  private var startX = mouse.x
  private var startY = mouse.y
  /** -1 for none */
  private var axis = -1
  /** all but the axis */
  private var isPlane = false
  private var isSecond = false
  private var digits = ""
  private var isNegative = false
  /** what they say */
  private var number = 0.0
  private var held = make()

  def drag: HandleDrag = held

  /** as it is typed, null while the mouse leads */
  def typed: String | Null = if (!isTyped) null else if (isNegative) s"-$digits" else digits

  private def isTyped: Boolean = isNegative || !digits.isEmpty

  /** once a frame, before the mouse */
  def read(input: FrameInput): Unit = {
    val next = PlaceMotion.pressed(input)
    if (next != null && next != motion) {
      motion = next
      startX = mouse.x
      startY = mouse.y
      digits = ""
      isNegative = false
      remake()
    }
    var i = 0
    while (i < PlaceKeys.axes.length) {
      if (input.wasPressed(PlaceKeys.axes(i)) && (stretches || motion != PlaceMotion.Scale)) {
        press(i, input.isShiftDown && motion != PlaceMotion.Turn)
        remake()
      }
      i += 1
    }
    if (readNumber(input)) remake()
  }

  /** @return as [[HandleDrag.follow]] */
  def follow(steps: PlaceSteps | Null): Boolean = {
    if (isTyped) held.set(number) else held.follow(view, mouse.x, mouse.y, steps)
  }

  private def press(number: Int, isPlane: Boolean): Unit = {
    val isSame = axis == number && this.isPlane == isPlane
    if (isSame && isSecond) axis = -1 else axis = number
    isSecond = isSame && !isSecond
    this.isPlane = isPlane
  }

  /** @return whether it is another */
  private def readNumber(input: FrameInput): Boolean = {
    val oldDigits = digits
    val wasNegative = isNegative
    var digit = 0
    while (digit < 10) {
      if (input.wasPressed(GLFW_KEY_0 + digit) || input.wasPressed(GLFW_KEY_KP_0 + digit)) digits += digit
      digit += 1
    }
    if ((input.wasPressed(GLFW_KEY_PERIOD) || input.wasPressed(GLFW_KEY_KP_DECIMAL)) && !digits.contains('.')) digits += "."
    if (input.wasPressed(GLFW_KEY_MINUS) || input.wasPressed(GLFW_KEY_KP_SUBTRACT)) isNegative = !isNegative
    if (input.wasPressed(GLFW_KEY_BACKSPACE)) if (digits.isEmpty) isNegative = false else digits = digits.dropRight(1)
    (digits ne oldDigits) || isNegative != wasNegative
  }

  /** metres, radians or how many times larger */
  private def readTyped: Double = {
    val size = if (digits.isEmpty || digits == ".") 0 else digits.toDouble
    (if (isNegative) -size else size) * (if (motion == PlaceMotion.Turn) Math.PI / 180 else 1)
  }

  private def remake(): Unit = {
    number = readTyped
    held = make()
  }

  private def make(): HandleDrag = {
    val isByAxes = isPlane && (if (motion == PlaceMotion.Move) !isTyped else motion == PlaceMotion.Scale)
    // a number is along one axis: of a plane the first that is in it, the world's x where there is none
    val chosen = if (!isTyped || motion != PlaceMotion.Move) axis else if (axis < 0) 0 else if (!isPlane) axis else if (axis == 0) 1 else 0
    val handle =
      if (motion == PlaceMotion.Scale) if (axis < 0 || !stretches) PlaceHandle.Scale else PlaceHandle.at((if (isByAxes) PlaceHandle.StretchYZ else PlaceHandle.StretchX).ordinal + axis)
      else if (chosen < 0) if (motion == PlaceMotion.Move) PlaceHandle.MoveXY else PlaceHandle.TurnZ
      else PlaceHandle.at((if (isByAxes) PlaceHandle.MoveYZ else motion.handle).ordinal + chosen)
    val along = if (chosen < 0) HandleAxes.OfView else if (axis >= 0 && ofThing != isSecond) HandleAxes.OfThing else HandleAxes.OfWorld
    new HandleDrag(handle, start, along, radius = 0, view, startX, startY, size = null, anchor = start.pose.origin, cone = null, across = Pga3dVector.zero)
  }
}


private object PlaceKeys {
  /** of the engine's x, y and z: y is up */
  private val axes = Array(GLFW_KEY_X, GLFW_KEY_Y, GLFW_KEY_Z)
}
