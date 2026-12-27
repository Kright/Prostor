package me.kright.prostor.glfw

import me.kright.prostor.vulkan.VulkanTestWindow
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VkInstance

import scala.util.Using

/** Small, on the desktop for a moment: it has no border and does not take the keyboard, somebody may be typing.
 *
 * @param isVisible NVIDIA does not follow the size of a window that is not */
final class GlfwTestWindow(glfw: Glfw, width: Int, height: Int, isVisible: Boolean) extends VulkanTestWindow {
  private var current = make(width, height)

  def glfwWindow: GlfwWindow = current

  /** by the desktop already, and no event of it is read */
  def resizeUnheard(width: Int, height: Int): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    glfwSetWindowSize(current.handle, width, height)
    val (now, ignored) = (stack.mallocInt(1), stack.mallocInt(1))
    val until = System.nanoTime() + GlfwTestWindow.patienceNs
    while ({ glfwGetWindowSize(current.handle, now, ignored); now.get(0) != width }) {
      if (System.nanoTime() > until) throw new IllegalStateException(s"the window is ${now.get(0)} wide and not $width")
      Thread.sleep(2)
    }
  }

  /** another window in place of this one, gone from under its surface */
  def replace(): Unit = {
    val (width, height) = (current.width, current.height)
    current.close()
    current = make(width, height)
  }

  override def resize(width: Int, height: Int): Unit = GlfwTestWindow.resize(current, width, height)

  override protected def makeSurface(instance: VkInstance): Long = current.createSurface(instance)

  override protected def currentWidth: Int = current.width

  override protected def currentHeight: Int = current.height

  override def close(): Unit = current.close()

  private def make(width: Int, height: Int): GlfwWindow = {
    GlfwTestWindow.hint(isVisible)
    val window = new GlfwWindow(glfw, "a test of Prostor", width, height)
    GlfwTestWindow.resize(window, width, height)
    window
  }
}


object GlfwTestWindow {
  private val patienceNs = 5_000_000_000L

  /** To so many pixels whatever the scale of the desktop is, and waits: the window manager gets to it when it likes. */
  def resize(window: GlfwWindow, width: Int, height: Int): Unit = {
    glfwSetWindowSize(window.handle, width, height)
    val until = System.nanoTime() + patienceNs
    while (window.width != width || window.height != height) {
      if (System.nanoTime() > until) throw new IllegalStateException(s"the window is ${window.width}x${window.height} and not ${width}x$height")
      Thread.sleep(2)
      window.glfw.poll()
    }
  }

  def hint(isVisible: Boolean): Unit = {
    glfwDefaultWindowHints()
    glfwWindowHint(GLFW_VISIBLE, if (isVisible) GLFW_TRUE else GLFW_FALSE)
    glfwWindowHint(GLFW_FOCUS_ON_SHOW, GLFW_FALSE)
    glfwWindowHint(GLFW_FOCUSED, GLFW_FALSE)
    glfwWindowHint(GLFW_DECORATED, GLFW_FALSE)
  }
}
