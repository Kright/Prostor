package me.kright.prostor.engine

import me.kright.prostor.glfw.GlfwController
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWGamepadState
import org.lwjgl.system.MemoryUtil

import scala.collection.immutable.ArraySeq

/** The first gamepad there is, by the names GLFW has for its sticks and buttons: `FrameInput.pad`. One of your own is held by nobody, or by a test. */
final class Gamepad {
  /** as GLFW has it: from -1 to 1 all the way, a trigger too */
  val state: GLFWGamepadState = GLFWGamepadState.create()
  private var isThere, isKnown = false
  private var before, now = 0

  /** a new frame: what is down stays down */
  private[engine] def begin(): Unit = before = now

  private[engine] def read(controllers: ArraySeq[GlfwController]): Unit = {
    if (!isKnown && controllers.nonEmpty) {
      isKnown = true
      val mapping = MemoryUtil.memASCII(Gamepad.steamDeck)
      try glfwUpdateGamepadMappings(mapping) finally MemoryUtil.memFree(mapping)
    }
    isThere = false
    var i = 0
    while (i < controllers.length && !isThere) {
      isThere = glfwGetGamepadState(controllers(i).slot, state)
      i += 1
    }
    hold(if (isThere) Gamepad.buttonsOf(state) else 0)
  }

  /** In place of what is held, once a frame.
   *
   * @param buttons that are down in it, a bit for each `GLFW_GAMEPAD_BUTTON_…` */
  def hold(buttons: Int): Unit = {
    before = now
    now = buttons
  }

  /** A gamepad that is made up, for a run without a window.
   *
   * @param axes by `GLFW_GAMEPAD_AXIS_…`, from -1 to 1: a trigger rests at -1 */
  def hold(buttons: Int, axes: Map[Int, Double]): Unit = {
    isThere = true
    for (index <- 0 to GLFW_GAMEPAD_AXIS_LAST) state.axes(index, axes.getOrElse(index, if (index < GLFW_GAMEPAD_AXIS_LEFT_TRIGGER) 0.0 else -1.0).toFloat)
    hold(buttons)
  }

  def isConnected: Boolean = isThere

  /** @param button `GLFW_GAMEPAD_BUTTON_…` */
  def isDown(button: Int): Boolean = (now >> button & 1) != 0

  def wasPressed(button: Int): Boolean = isDown(button) && (before >> button & 1) == 0

  /** Of a stick, fine near the middle, where one at rest is seldom at 0.
   *
   * @param index `GLFW_GAMEPAD_AXIS_…` */
  def axis(index: Int): Double = if (!isThere) 0 else {
    val value = state.axes(index)
    Math.signum(value) * Gamepad.fine(Math.abs(value))
  }

  /** Of a trigger, 0 to 1, fine at its beginning.
   *
   * @param index `GLFW_GAMEPAD_AXIS_…_TRIGGER` */
  def trigger(index: Int): Double = if (isThere) Gamepad.fine(0.5 + 0.5 * state.axes(index)) else 0
}


object Gamepad {
  private inline val rest = 0.12

  private def fine(way: Double): Double = {
    val beyond = Math.max(0, way - rest) / (1 - rest)
    beyond * beyond
  }

  private def buttonsOf(state: GLFWGamepadState): Int = {
    var bits = 0
    var button = 0
    while (button <= GLFW_GAMEPAD_BUTTON_LAST) {
      if (state.buttons(button) == GLFW_PRESS) bits |= 1 << button
      button += 1
    }
    bits
  }

  /** Without Steam, once Options is held for half a second. GLFW 3.4 has a line for it that names its triggers as axes 8 and 9; it counts those as hats, finds four axes and throws the line away. */
  private val steamDeck = "03000000de2800000512000010010000,Steam Deck,a:b3,b:b4,back:b11,dpdown:b17,dpleft:b18,dpright:b19,dpup:b16,guide:b13,leftshoulder:b7,leftstick:b14,lefttrigger:b9," +
    "leftx:a0,lefty:a1,rightshoulder:b8,rightstick:b15,righttrigger:b10,rightx:a2,righty:a3,start:b12,x:b5,y:b6,platform:Linux,"
}
