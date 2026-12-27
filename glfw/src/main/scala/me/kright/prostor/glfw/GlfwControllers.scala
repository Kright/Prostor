package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.{GLFW_JOYSTICK_LAST, glfwJoystickPresent}

import scala.collection.immutable.ArraySeq

/** The controllers that are plugged in. The first call of GLFW about them opens all of the machine, so a program without them makes none. */
final class GlfwControllers(glfw: Glfw) {
  private val bySlot = new Array[GlfwController | Null](GLFW_JOYSTICK_LAST + 1)
  private var present = ArraySeq.empty[GlfwController]

  /** the same objects until one is plugged in or out */
  def connected: ArraySeq[GlfwController] = present

  /** once a frame, after `Glfw.poll`, which finds those that come */
  def read(): Unit = {
    glfw.requireThread()
    var isChanged = false
    var slot = 0
    while (slot < bySlot.length) {
      val isPresent = glfwJoystickPresent(slot)
      if (isPresent != (bySlot(slot) != null)) {
        bySlot(slot) = if (isPresent) new GlfwController(slot) else null
        isChanged = true
      }
      val controller = bySlot(slot)
      if (controller != null) controller.read()
      slot += 1
    }
    if (isChanged) present = bySlot.flatMap(controller => Option(controller)).to(ArraySeq)
  }
}
