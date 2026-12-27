package me.kright.prostor.glfw

import me.kright.prostor.natives.LwjglNatives
import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWMonitorCallback
import org.lwjgl.glfw.GLFWVulkan.glfwGetRequiredInstanceExtensions
import org.lwjgl.system.MemoryUtil.memUTF8

import scala.collection.immutable.ArraySeq

/** GLFW from its start to its end, one at a time. It and all of the module belong to the thread of `main`, the one that makes it.
 *
 * @param hasDesktop false for windows that nobody sees, on any system and on one without a display: they live in memory, with a monitor, a clipboard and a focus of their own */
final class Glfw(val hasDesktop: Boolean = true) extends AutoCloseable {
  LwjglNatives.load("lwjgl-glfw", classOf[GLFW])
  if (glfwGetPlatform() != 0) throw new IllegalStateException("GLFW is started already: one Glfw serves all windows")
  if (!hasDesktop) glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_NULL)
  try if (!glfwInit()) throw GlfwException.ofLastError("GLFW does not start")
  // a hint outlives the end of GLFW
  finally if (!hasDesktop) glfwInitHint(GLFW_PLATFORM, GLFW_ANY_PLATFORM)

  private val thread = Thread.currentThread()
  private val windows = new java.util.ArrayList[GlfwWindow]()
  private var isMonitorGone = false
  private val monitorsChanged = GLFWMonitorCallback.create { (_, event) =>
    windows.forEach(_.monitorsHaveChanged())
    if (event == GLFW_DISCONNECTED) isMonitorGone = true
  }
  glfwSetMonitorCallback(monitorsChanged)

  /** for the `VulkanInstance` */
  def surfaceExtensions: ArraySeq[String] = {
    val names = glfwGetRequiredInstanceExtensions()
    if (names == null) throw GlfwException.ofLastError("GLFW names no extensions for a surface of Vulkan")
    ArraySeq.tabulate(names.remaining())(i => memUTF8(names.get(i)))
  }

  /** From left to right, as they are now. Asks the system: not for every frame. */
  def monitors: ArraySeq[GlfwMonitor] = {
    requireThread()
    GlfwMonitor.all()
  }

  /** whether one window may lie over several monitors: not on Wayland, which lets no program place a window */
  def canSpan: Boolean = glfwGetPlatform() != GLFW_PLATFORM_WAYLAND

  /** Once a frame, after its waits and before its input is read: takes the events and begins the input of all windows anew. */
  def poll(): Unit = {
    requireThread()
    var i = 0
    while (i < windows.size) {
      windows.get(i).beginInput()
      i += 1
    }
    glfwPollEvents()
    if (isMonitorGone) {
      isMonitorGone = false
      val left = monitors
      windows.forEach(_.leaveMonitorsBut(left))
    }
  }

  /** after its windows */
  override def close(): Unit = {
    requireThread()
    if (!windows.isEmpty) throw new IllegalStateException(s"GLFW is closed before its window \"${windows.get(0).title}\"")
    glfwSetMonitorCallback(null)
    monitorsChanged.free()
    glfwTerminate()
  }

  private[glfw] def add(window: GlfwWindow): Unit = windows.add(window)

  private[glfw] def remove(window: GlfwWindow): Unit = windows.remove(window)

  private[glfw] def requireThread(): Unit = {
    val caller = Thread.currentThread()
    if (caller ne thread) throw new IllegalStateException(s"GLFW belongs to $thread and is called from $caller")
  }
}
