package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryStack

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** where a window is, in units of the desktop */
private[glfw] final case class GlfwWindowPlace(x: Int, y: Int, width: Int, height: Int, isDecorated: Boolean) derives CanEqual {
  def areaOn(monitor: GlfwMonitor): Long = {
    val overlapX = Math.min(x + width, monitor.x + monitor.width) - Math.max(x, monitor.x)
    val overlapY = Math.min(y + height, monitor.y + monitor.height) - Math.max(y, monitor.y)
    Math.max(overlapX, 0).toLong * Math.max(overlapY, 0)
  }

  /** `scale` times as large, or less if `room` is too small for that, and moved only as far as it would look out of it on the right or below */
  def grown(scale: Double, room: GlfwWindowPlace): GlfwWindowPlace = {
    val times = Math.min(scale, Math.min(room.width.toDouble / width, room.height.toDouble / height))
    val newWidth = Math.round(width * times).toInt
    val newHeight = Math.round(height * times).toInt
    copy(
      x = Math.min(x, room.x + room.width - newWidth),
      y = Math.min(y, room.y + room.height - newHeight),
      width = newWidth,
      height = newHeight)
  }

  /** itself while a monitor shows some of it, else the middle of the first one: a monitor may be gone, and Windows puts what is minimized
   * far away */
  def shownOn(monitors: ArraySeq[GlfwMonitor]): GlfwWindowPlace = {
    if (monitors.isEmpty || monitors.exists(areaOn(_) > 0)) return this
    val first = monitors.head
    val fittingWidth = Math.min(width, first.width)
    val fittingHeight = Math.min(height, first.height)
    copy(
      x = first.x + (first.width - fittingWidth) / 2,
      y = first.y + (first.height - fittingHeight) / 2,
      width = fittingWidth,
      height = fittingHeight)
  }
}


private[glfw] object GlfwWindowPlace {
  def of(window: Long): GlfwWindowPlace = Using.resource(MemoryStack.stackPush()) { stack =>
    val (x, y) = (stack.callocInt(1), stack.callocInt(1))
    val (width, height) = (stack.mallocInt(1), stack.mallocInt(1))
    if (glfwGetPlatform() != GLFW_PLATFORM_WAYLAND) glfwGetWindowPos(window, x, y)
    glfwGetWindowSize(window, width, height)
    GlfwWindowPlace(x.get(0), y.get(0), width.get(0), height.get(0), isDecorated = glfwGetWindowAttrib(window, GLFW_DECORATED) == GLFW_TRUE)
  }

  /** what the work area of `monitor` has for the window within its border */
  def roomOn(monitor: GlfwMonitor, window: Long): GlfwWindowPlace = Using.resource(MemoryStack.stackPush()) { stack =>
    val (x, y, width, height) = (stack.mallocInt(1), stack.mallocInt(1), stack.mallocInt(1), stack.mallocInt(1))
    val (left, top, right, bottom) = (stack.callocInt(1), stack.callocInt(1), stack.callocInt(1), stack.callocInt(1))
    glfwGetMonitorWorkarea(monitor.handle, x, y, width, height)
    glfwGetWindowFrameSize(window, left, top, right, bottom)
    GlfwWindowPlace(
      x = x.get(0) + left.get(0),
      y = y.get(0) + top.get(0),
      width = width.get(0) - left.get(0) - right.get(0),
      height = height.get(0) - top.get(0) - bottom.get(0),
      isDecorated = false)
  }

  /** without a border over all of the monitors */
  def over(monitors: ArraySeq[GlfwMonitor]): GlfwWindowPlace = {
    val x = monitors.map(_.x).min
    val y = monitors.map(_.y).min
    GlfwWindowPlace(x, y,
      width = monitors.map(monitor => monitor.x + monitor.width).max - x,
      height = monitors.map(monitor => monitor.y + monitor.height).max - y,
      isDecorated = false)
  }
}
