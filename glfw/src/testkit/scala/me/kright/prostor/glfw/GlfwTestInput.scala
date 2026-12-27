package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.*
import org.lwjgl.system.{Callback, CallbackI, MemoryStack}

import scala.util.Using

/** What GLFW would tell of a user, told to a window by the callbacks that are set on it: nobody's keyboard is touched. */
object GlfwTestInput {
  private var isTelling = false

  /** The window hears nobody else meanwhile. One that is shown hears of the pointer of its display too, some turns after it is open or has let the mouse go:
   * where that stands, in place of where a test has told. */
  def alone[T](window: GlfwWindow)(body: => T): T = Using.Manager { own =>
    val handle = window.handle
    own(heard[GLFWKeyCallbackI, GLFWKeyCallback](glfwSetKeyCallback(handle, _))(to => (w, key, scancode, action, mods) => if (isTelling) to.invoke(w, key, scancode, action, mods)))
    own(heard[GLFWCharCallbackI, GLFWCharCallback](glfwSetCharCallback(handle, _))(to => (w, codePoint) => if (isTelling) to.invoke(w, codePoint)))
    own(heard[GLFWMouseButtonCallbackI, GLFWMouseButtonCallback](glfwSetMouseButtonCallback(handle, _))(to => (w, button, action, mods) => if (isTelling) to.invoke(w, button, action, mods)))
    own(heard[GLFWCursorPosCallbackI, GLFWCursorPosCallback](glfwSetCursorPosCallback(handle, _))(to => (w, x, y) => if (isTelling) to.invoke(w, x, y)))
    own(heard[GLFWCursorEnterCallbackI, GLFWCursorEnterCallback](glfwSetCursorEnterCallback(handle, _))(to => (w, isInside) => if (isTelling) to.invoke(w, isInside)))
    own(heard[GLFWScrollCallbackI, GLFWScrollCallback](glfwSetScrollCallback(handle, _))(to => (w, x, y) => if (isTelling) to.invoke(w, x, y)))
    own(heard[GLFWWindowFocusCallbackI, GLFWWindowFocusCallback](glfwSetWindowFocusCallback(handle, _))(to => (w, isFocused) => if (isTelling) to.invoke(w, isFocused)))
    body
  }.get

  def key(window: GlfwWindow, key: Int, action: Int): Unit =
    tell[GLFWKeyCallbackI, GLFWKeyCallback](glfwSetKeyCallback(window.handle, _))(_.invoke(window.handle, key, 0, action, 0))

  def typed(window: GlfwWindow, codePoint: Int): Unit =
    tell[GLFWCharCallbackI, GLFWCharCallback](glfwSetCharCallback(window.handle, _))(_.invoke(window.handle, codePoint))

  def button(window: GlfwWindow, button: Int, action: Int): Unit =
    tell[GLFWMouseButtonCallbackI, GLFWMouseButtonCallback](glfwSetMouseButtonCallback(window.handle, _))(_.invoke(window.handle, button, action, 0))

  def move(window: GlfwWindow, x: Double, y: Double): Unit =
    tell[GLFWCursorPosCallbackI, GLFWCursorPosCallback](glfwSetCursorPosCallback(window.handle, _))(_.invoke(window.handle, x, y))

  def enter(window: GlfwWindow, isInside: Boolean): Unit =
    tell[GLFWCursorEnterCallbackI, GLFWCursorEnterCallback](glfwSetCursorEnterCallback(window.handle, _))(_.invoke(window.handle, isInside))

  def scroll(window: GlfwWindow, x: Double, y: Double): Unit =
    tell[GLFWScrollCallbackI, GLFWScrollCallback](glfwSetScrollCallback(window.handle, _))(_.invoke(window.handle, x, y))

  def drop(window: GlfwWindow, names: String*): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    tell[GLFWDropCallbackI, GLFWDropCallback](glfwSetDropCallback(window.handle, _))(_.invoke(window.handle, names.length, stack.pointers(names.map(stack.UTF8(_))*).address))
  }

  /** @param set one of `glfwSet…Callback`: gives what was there */
  private def tell[I <: CallbackI, C <: Callback & I](set: (I | Null) => C | Null)(invoke: C => Unit): Unit = {
    val callback = set(null).nn
    set(callback)
    val wasTelling = isTelling
    isTelling = true
    try invoke(callback) finally isTelling = wasTelling
  }

  /** @param through a callback that calls the one before it, or does not; until it is closed */
  private def heard[I <: CallbackI, C <: Callback & I](set: (I | Null) => C | Null)(through: C => I): AutoCloseable = {
    val before = set(null).nn
    set(through(before))
    () => set(before).nn.free()
  }
}
