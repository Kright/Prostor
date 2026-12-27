package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.{memGetByte, memGetFloat, memGetInt}

/** A wheel, pedals, a stick or a gamepad, in one frame.
 *
 * @param slot `GLFW_JOYSTICK_…` */
final class GlfwController private[glfw](val slot: Int) {
  val name: String = String.valueOf(glfwGetJoystickName(slot))
  /** of the kind of device, to keep settings by; two equal ones have the same */
  val guid: String = String.valueOf(glfwGetJoystickGUID(slot))
  /** from -1 to 1 */
  val axes: Array[Float] = new Array[Float](countOf(nglfwGetJoystickAxes(slot, _)))
  /** hats after the buttons, four each: up, right, down, left */
  val buttons: GlfwButtons = new GlfwButtons(countOf(nglfwGetJoystickButtons(slot, _)))

  /** while it is plugged in; GLFW gives null for the axes or the buttons of a device that has none */
  private[glfw] def read(): Unit = {
    val stack = MemoryStack.stackPush()
    try {
      val count = stack.ncalloc(4, 1, 4)
      val ofAxes = nglfwGetJoystickAxes(slot, count)
      var i = 0
      val axisCount = Math.min(memGetInt(count), axes.length)
      while (i < axisCount) {
        axes(i) = memGetFloat(ofAxes + i * 4L)
        i += 1
      }

      val ofButtons = nglfwGetJoystickButtons(slot, count)
      buttons.begin()
      val buttonCount = Math.min(memGetInt(count), buttons.count)
      i = 0
      while (i < buttonCount) {
        buttons.set(i, isDown = memGetByte(ofButtons + i) == GLFW_PRESS)
        i += 1
      }
    } finally stack.close()
  }

  override def toString: String = s"$name, ${axes.length} axes, ${buttons.count} buttons"

  private def countOf(ask: Long => Long): Int = {
    val stack = MemoryStack.stackPush()
    try {
      val count = stack.ncalloc(4, 1, 4)
      ask(count)
      memGetInt(count)
    } finally stack.close()
  }
}
