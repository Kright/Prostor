package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.{GLFW_NO_ERROR, glfwGetError}
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.memUTF8

import scala.util.Using

/** the system does not give what is asked of it */
final class GlfwException(message: String) extends RuntimeException(message)


object GlfwException {
  /** with what GLFW says of its last error */
  def ofLastError(what: String): GlfwException = Using.resource(MemoryStack.stackPush()) { stack =>
    val description = stack.mallocPointer(1)
    val code = glfwGetError(description)
    new GlfwException(if (code == GLFW_NO_ERROR) what else s"$what: ${memUTF8(description.get(0))}")
  }
}
