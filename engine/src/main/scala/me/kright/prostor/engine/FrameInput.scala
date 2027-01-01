package me.kright.prostor.engine

import me.kright.prostor.glfw.{Glfw, GlfwButtons, GlfwController, GlfwControllers, GlfwWindow}
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** What the user does in this frame, in whichever window. Without a window it is what a test writes into it: all is open. */
final class FrameInput {
  /** by `GLFW_KEY_…` */
  val keys: GlfwButtons = new GlfwButtons(GLFW_KEY_LAST + 1)
  /** by `GLFW_MOUSE_BUTTON_…` */
  val mouseButtons: GlfwButtons = new GlfwButtons(GLFW_MOUSE_BUTTON_LAST + 1)

  /** The place of the mouse in what all windows show, `y` down, in the pixels of `ProstorApp.width` and `height`: as `ProstorApp.pixel` takes it. They are those of the windows
   * times the `scale` of the settings. */
  var x, y = 0.0
  /** the move of the mouse in pixels of the windows */
  var dx, dy = 0.0
  /** steps, positive away from the user */
  var wheel = 0.0
  /** letters */
  var typed = ""
  /** Paths of files let go over a window, at [[x]], [[y]]. On Wayland the place comes some frames later, with [[isMouseInside]]. */
  var dropped: ArraySeq[String] = ArraySeq.empty
  /** whether any window has the focus */
  var isFocused = true
  /** whether the mouse is over any window, or held by it */
  var isMouseInside = true
  /** Something on the screen is there to be clicked: a [[MouseHold]] lets the mouse go meanwhile. `nextFrame` sets it by the panels of F1 and F2, a program with a menu of its
   * own after it: `if (menu.isOpen) app.input.needsPointer = true`. */
  var needsPointer = false
  /** From the next frame on the pointer is hidden and moves for ever, in the window it is over; for turning a camera. */
  var capturesMouse = false
  /** The keys and the right button mean something else now, a number that is typed: cameras leave them. Set by the [[PlaceHandles]] that follow this input, until their next turn. */
  var areKeysTaken = false

  private var ofControllers: GlfwControllers | Null = null
  private var wantsControllers = false
  private var ownPad: Gamepad | Null = null

  /** wheels, pedals, gamepads. From the frame after the first question: asking for them opens all of the machine. */
  def controllers: ArraySeq[GlfwController] = {
    wantsControllers = true
    val known = ofControllers
    if (known == null) ArraySeq.empty else known.connected
  }

  /** The first gamepad, by the names of its buttons; as [[controllers]], from the frame after the first question. Without a window it is what a test holds. */
  def pad: Gamepad = {
    wantsControllers = true
    val known = ownPad
    if (known != null) known else {
      val made = new Gamepad
      ownPad = made
      made
    }
  }

  def isDown(key: Int): Boolean = keys.isDown(key)

  def wasPressed(key: Int): Boolean = keys.wasPressed(key)

  /** Two keys that go two ways: 1 while `plus` is down, -1 while `minus` is, 0 for both or none, and while the keys are taken. */
  def axis(plus: Int, minus: Int): Double = if (areKeysTaken) 0 else (if (isDown(plus)) 1.0 else 0.0) - (if (isDown(minus)) 1.0 else 0.0)

  /** either of the two */
  def isShiftDown: Boolean = isDown(GLFW_KEY_LEFT_SHIFT) || isDown(GLFW_KEY_RIGHT_SHIFT)

  def isCtrlDown: Boolean = isDown(GLFW_KEY_LEFT_CONTROL) || isDown(GLFW_KEY_RIGHT_CONTROL)

  def isAltDown: Boolean = isDown(GLFW_KEY_LEFT_ALT) || isDown(GLFW_KEY_RIGHT_ALT)

  /** a new frame: what is down stays down */
  def begin(): Unit = {
    keys.begin()
    mouseButtons.begin()
    dx = 0
    dy = 0
    wheel = 0
    typed = ""
    dropped = ArraySeq.empty
    if (ownPad != null) ownPad.nn.begin()
  }

  /** a new frame, after `Glfw.poll` and the `begin` of the panels
   *
   * @param windows from left to right, as their pictures lie
   * @param panels  what they take, a click or a letter, is not here
   * @param scale   pixels of the picture for one of a window */
  def read(windows: ArraySeq[GlfwWindow], panels: WindowPanels | Null = null, scale: Double = 1): Unit = {
    begin()
    val areKeysFree = panels == null || !panels.imgui.wantsKeys
    val isMouseFree = panels == null || !panels.imgui.wantsMouse
    join(keys, windows, areKeysFree)(_.keys)
    join(mouseButtons, windows, isMouseFree)(_.mouse.buttons)

    isFocused = false
    isMouseInside = false
    var left = 0
    var i = 0
    while (i < windows.length) {
      val window = windows(i)
      val mouse = window.mouse
      isFocused ||= window.isFocused
      if (mouse.isInside || mouse.isCaptured) {
        isMouseInside = true
        x = (left + mouse.x) * scale
        y = mouse.y * scale
      }
      if (isMouseFree) {
        dx += mouse.dx
        dy += mouse.dy
        wheel += mouse.wheelY
      }
      // adding nothing makes an object too
      if (areKeysFree && !window.typed.isEmpty) typed += window.typed
      if (window.dropped.nonEmpty) dropped ++= window.dropped
      mouse.isCaptured = capturesMouse && (mouse.isCaptured || mouse.isInside)
      left += window.width
      i += 1
    }
    if (wantsControllers && windows.nonEmpty) readControllers(windows(0).glfw)
  }

  private def readControllers(glfw: Glfw): Unit = {
    var known = ofControllers
    if (known == null) {
      known = new GlfwControllers(glfw)
      ofControllers = known
    }
    known.read()
    if (ownPad != null) ownPad.nn.read(known.connected)
  }

  /** down in any window */
  private def join(to: GlfwButtons, windows: ArraySeq[GlfwWindow], areFree: Boolean)(of: GlfwWindow => GlfwButtons): Unit = {
    var button = 0
    while (button < to.count) {
      var isDown, wasPressed = false
      var i = 0
      while (areFree && i < windows.length) {
        val from = of(windows(i))
        isDown ||= from.isDown(button)
        wasPressed ||= from.wasPressed(button)
        i += 1
      }
      if (wasPressed) {
        to.set(button, isDown = false)
        to.set(button, isDown = true)
      }
      to.set(button, isDown)
      button += 1
    }
  }
}
