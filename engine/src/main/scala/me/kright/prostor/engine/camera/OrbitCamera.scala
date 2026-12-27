package me.kright.prostor.engine.camera

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.engine.{ButtonTaken, FrameInput, given}
import org.lwjgl.glfw.GLFW.*

/** A camera that goes round a point, by the mouse and the keys of Blender. The middle button goes round, with Shift aside, with Ctrl nearer, as the wheel does.
 * Numpad: 1, 3, 7 from the front (+z), the right (+x) and the top, with Ctrl from the other side; 9 from the opposite one; 2, 4, 6, 8 by 15 degrees, with Ctrl aside;
 * 5 without perspective; + and - nearer and farther; `.` and Home to [[chosen]] and to [[all]]. Shift+` flies as a [[FlyingCamera]] that holds the mouse: a click,
 * Enter or Shift+` again stays there, Esc or the right button goes back. For `app.look(camera)`. */
final class OrbitCamera(first: OrbitView) {
  /** what `.` of the numpad goes to; asked when it is pressed, and null for nothing */
  var chosen: () => Pga3dAABB | Null = () => null
  /** what Home goes to */
  var all: () => Pga3dAABB | Null = () => null
  /** Alt with the left button is the middle one, for a mouse without it and a touchpad: such a press is not in the input any more. */
  var emulatesMiddleButton = false
  /** Digits, `-`, `=` and `.` over the letters are those of the numpad, for a laptop. */
  var emulatesNumpad = false
  /** by which `app.look` is called; for [[all]], [[chosen]] and a point that goes with the mouse */
  var fovY = 1.0
  /** a move over 1000 pixels turns by 400 degrees */
  var radiansPerPixel = 0.007
  /** of a change by a key */
  var glideSeconds = 0.2
  /** without perspective, by `app.look(camera)`: what is as far as the target stays as large. 5 of the numpad changes it. */
  var isOrthographic = false
  /** "Auto Perspective" of Blender: a view along an axis by [[look]] is orthographic, and [[turn]] from one has perspective again */
  var changesPerspective = true
  /** the one of the flight; its `speed` stays from one to the next */
  val flying = new FlyingCamera(first.eye, speed = 2.5, holdsMouse = true)

  private var now, from, goal = first
  private var glided = Double.PositiveInfinity
  private var beforeFlight: OrbitView | Null = null
  private var isDragged = false
  private var lastX, lastY = 0.0
  private val altClick, endClick = new ButtonTaken(GLFW_MOUSE_BUTTON_LEFT)
  private val endRight = new ButtonTaken(GLFW_MOUSE_BUTTON_RIGHT)

  /** where it is, in the midst of a glide and of a flight too */
  def view: OrbitView = if (isFlying) flown else now

  /** as Shift+` */
  def beginFlight(): Unit = if (!isFlying) {
    flying.position = now.eye
    flying.yaw = now.yaw
    flying.pitch = now.pitch
    beforeFlight = now
  }

  /** at once; ends a glide and a flight */
  def view_=(view: OrbitView): Unit = {
    beforeFlight = null
    now = view
    goal = view
    glided = Double.PositiveInfinity
  }

  /** within [[glideSeconds]]; ends a flight */
  def glideTo(view: OrbitView): Unit = {
    from = this.view
    now = from
    beforeFlight = null
    goal = view
    glided = 0
  }

  /** as by 1, 3 and 7 of the numpad */
  def look(side: OrbitSide): Unit = {
    if (changesPerspective) isOrthographic = true
    glideTo(goal.copy(yaw = side.yaw, pitch = side.pitch))
  }

  /** Goes round, radians, as by the middle button. This and the two after it are at once, and a glide goes on.
   *
   * @param glides as by 4 and 8 of the numpad */
  def turn(yaw: Double, pitch: Double, glides: Boolean = false): Unit = if (yaw != 0 || pitch != 0) {
    if (changesPerspective && OrbitSide.of(goal) != null) isOrthographic = false
    if (glides) glideTo(turned(goal, yaw, pitch)) else change(turned(_, yaw, pitch))
  }

  /** aside in the plane of the picture, by shares of its height */
  def slide(right: Double, up: Double): Unit = change(aside(_, right, up))

  /** @param halves 1: half as far from the target */
  def approach(halves: Double): Unit = change(nearer(_, -halves))

  /** of the view with perspective, for an `app.look` of one's own */
  def pose: Pga3dMotor = if (isFlying) flying.pose else now.pose

  def isFlying: Boolean = beforeFlight != null

  /** Of its displays, metres: a hundredth of the way to the target and 0.1 at most, so that a thing of some centimetres is seen from as near. `app.look(camera)` goes by it, displays
   * of one's own by `displays.copy(near = camera.near)`. */
  def near: Double = Math.clamp(now.distance * OrbitCamera.nearShare, OrbitCamera.leastNear, OrbitCamera.mostNear)

  /** Once a frame, before the program answers a click. While [[PlaceHandles]] are held by keys it leaves the input to them.
   *
   * @param dt     seconds since the frame before
   * @param height of a display, `app.height` */
  def follow(input: FrameInput, dt: Double, height: Int): Unit = {
    altClick.read(input)
    endClick.read(input)
    endRight.read(input)
    if (isFlying) fly(input, dt)
    else {
      drag(input, height)
      if (!input.areKeysTaken) readKeys(input)
      if (!isFlying) glide(dt)
    }
    lastX = input.x
    lastY = input.y
  }

  private def glide(dt: Double): Unit = if (glided < glideSeconds) {
    glided += dt
    val share = glided / glideSeconds
    now = if (share >= 1) goal else from.mixed(goal, share * share * (3 - 2 * share))
  }

  private def drag(input: FrameInput, height: Int): Unit = {
    if (emulatesMiddleButton && input.isAltDown && input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT)) altClick.take(input)
    val wasDragged = isDragged
    isDragged = !input.areKeysTaken && (altClick.isDown || input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_MIDDLE))
    input.capturesMouse = isDragged
    if (isDragged && wasDragged) {
      val (right, up) = ((lastX - input.x) / height, (input.y - lastY) / height)
      if (input.isShiftDown) slide(right, up)
      else if (input.isCtrlDown) approach(-input.dy / OrbitCamera.pixelsToDouble)
      else turn(input.dx * radiansPerPixel, -input.dy * radiansPerPixel)
    }
    if (input.wheel != 0 && !input.areKeysTaken) approach(input.wheel * OrbitCamera.stepInDoubles)
  }

  /** a glide goes on to its end, changed as much */
  private def change(by: OrbitView => OrbitView): Unit = {
    from = by(from)
    now = by(now)
    goal = by(goal)
  }

  private def readKeys(input: FrameInput): Unit = {
    val isCtrl = input.isCtrlDown
    if (input.isShiftDown) { if (input.wasPressed(GLFW_KEY_GRAVE_ACCENT)) beginFlight() }
    else if (!input.isAltDown) {
      if (input.wasPressed(GLFW_KEY_HOME)) show(all())
      if (wasPressed(input, GLFW_KEY_KP_DECIMAL, GLFW_KEY_PERIOD)) show(chosen())
      if (isDigit(input, 1)) look(if (isCtrl) OrbitSide.Back else OrbitSide.Front)
      if (isDigit(input, 3)) look(if (isCtrl) OrbitSide.Left else OrbitSide.Right)
      if (isDigit(input, 7)) look(if (isCtrl) OrbitSide.Bottom else OrbitSide.Top)
      if (isDigit(input, 5)) isOrthographic = !isOrthographic
      if (isDigit(input, 9)) {
        val side = OrbitSide.of(goal)
        if (side != null) look(side.opposite) else turn(Math.PI, 0, glides = true)
      }
      val right = (if (isDigit(input, 6)) 1 else 0) - (if (isDigit(input, 4)) 1 else 0)
      val up = (if (isDigit(input, 8)) 1 else 0) - (if (isDigit(input, 2)) 1 else 0)
      if (right != 0 || up != 0) {
        if (isCtrl) glideTo(aside(goal, right * OrbitCamera.stepAside, up * OrbitCamera.stepAside))
        else turn(-right * OrbitCamera.stepAround, -up * OrbitCamera.stepAround, glides = true)
      }
      if (wasPressed(input, GLFW_KEY_KP_ADD, GLFW_KEY_EQUAL)) glideTo(nearer(goal, -OrbitCamera.stepInDoubles))
      if (wasPressed(input, GLFW_KEY_KP_SUBTRACT, GLFW_KEY_MINUS)) glideTo(nearer(goal, OrbitCamera.stepInDoubles))
    }
  }

  private def show(box: Pga3dAABB | Null): Unit = if (box != null) glideTo(goal.around(box, fovY))

  private def isDigit(input: FrameInput, digit: Int): Boolean = wasPressed(input, GLFW_KEY_KP_0 + digit, GLFW_KEY_0 + digit)

  private def wasPressed(input: FrameInput, numpad: Int, instead: Int): Boolean =
    input.wasPressed(numpad) || (emulatesNumpad && input.wasPressed(instead))

  /** by shares of the height of the picture, in the plane of the target */
  private def aside(view: OrbitView, right: Double, up: Double): OrbitView = {
    val metres = 2 * view.distance * Math.tan(fovY / 2)
    val pose = view.pose
    view.copy(target = view.target + (pose.axisY * up - pose.axisX * right) * metres)
  }

  private def turned(view: OrbitView, yaw: Double, pitch: Double): OrbitView =
    view.copy(yaw = Math.IEEEremainder(view.yaw + yaw, 2 * Math.PI), pitch = Math.clamp(view.pitch + pitch, -Math.PI / 2, Math.PI / 2))

  private def nearer(view: OrbitView, doubles: Double): OrbitView =
    view.copy(distance = Math.clamp(view.distance * Math.pow(2, doubles), OrbitCamera.nearest, OrbitCamera.farthest))

  private def flown: OrbitView = OrbitView(flying.position + flying.forward * now.distance, now.distance, flying.yaw, flying.pitch)

  private def fly(input: FrameInput, dt: Double): Unit = {
    val before = beforeFlight.nn
    if (input.wasPressed(GLFW_KEY_ESCAPE) || input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_RIGHT)) {
      endRight.take(input)
      input.capturesMouse = false
      glideTo(before)
    } else if (stays(input)) {
      endClick.take(input)
      input.capturesMouse = false
      view = flown
    } else flying.fly(input, dt)
  }

  private def stays(input: FrameInput): Boolean = !input.isFocused || input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT) ||
    input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_KP_ENTER) || (input.isShiftDown && input.wasPressed(GLFW_KEY_GRAVE_ACCENT))
}


private object OrbitCamera {
  /** of the wheel, + and -: 1.2 times nearer */
  private val stepInDoubles = Math.log(1.2) / Math.log(2)
  private inline val stepAround = Math.PI / 12
  /** of the height of the picture */
  private inline val stepAside = 0.05
  inline val pixelsToDouble = 150.0
  private inline val nearShare = 0.01
  /** metres */
  private inline val leastNear = 1e-4
  private inline val mostNear = 0.1
  private inline val nearest = 1e-3
  private inline val farthest = 1e6
}
