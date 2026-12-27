package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryStack

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A monitor at the moment it was asked, in units of the desktop.
 *
 * @param x         of its left edge, `y` of its top one
 * @param refreshHz 0 for a virtual one
 * @param widthM    as the monitor tells it, 0 or nonsense for some
 * @param scale     of fonts */
final case class GlfwMonitor(handle: Long,
                             name: String,
                             x: Int,
                             y: Int,
                             width: Int,
                             height: Int,
                             refreshHz: Int,
                             widthM: Double,
                             heightM: Double,
                             scale: Double) derives CanEqual


object GlfwMonitor {
  /** from left to right */
  private[glfw] def all(): ArraySeq[GlfwMonitor] = {
    val handles = glfwGetMonitors()
    if (handles == null) ArraySeq.empty
    else ArraySeq.tabulate(handles.remaining())(i => read(handles.get(i))).sortBy(monitor => (monitor.x, monitor.y))
  }

  private def read(handle: Long): GlfwMonitor = Using.resource(MemoryStack.stackPush()) { stack =>
    val (x, y) = (stack.mallocInt(1), stack.mallocInt(1))
    val (widthMm, heightMm) = (stack.mallocInt(1), stack.mallocInt(1))
    val (scaleX, scaleY) = (stack.mallocFloat(1), stack.mallocFloat(1))
    glfwGetMonitorPos(handle, x, y)
    glfwGetMonitorPhysicalSize(handle, widthMm, heightMm)
    glfwGetMonitorContentScale(handle, scaleX, scaleY)
    val mode = glfwGetVideoMode(handle)
    if (mode == null) throw GlfwException.ofLastError("a monitor without a video mode")
    GlfwMonitor(handle, String.valueOf(glfwGetMonitorName(handle)),
      x = x.get(0),
      y = y.get(0),
      width = mode.width(),
      height = mode.height(),
      refreshHz = mode.refreshRate(),
      widthM = widthMm.get(0) / 1e3,
      heightM = heightMm.get(0) / 1e3,
      scale = scaleX.get(0))
  }
}
