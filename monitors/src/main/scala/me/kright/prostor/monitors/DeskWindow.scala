package me.kright.prostor.monitors

import me.kright.prostor.glfw.GlfwWindow
import me.kright.prostor.view.{DisplayArea, Displays}

import scala.collection.immutable.ArraySeq

/** A window on the monitors of a desk: how far it goes over them, and through what a player looks then. No desk is an error: what cannot be is told by [[refusal]], and the window does
 * the next best. It belongs to the thread of GLFW. */
final class DeskWindow(val window: GlfwWindow) {
  private var changesBefore = -1
  private var current = new MonitorDesk(ArraySeq.empty, own = null)

  /** as it is since the window has moved last, or monitors have come or gone */
  def desk: MonitorDesk = {
    if (window.placeChanges != changesBefore) ask()
    current
  }

  /** why it goes over no three monitors, in words for a player; null if it can */
  def refusal: String | Null = desk.refusal

  /** by its size, so one that the user has drawn over three monitors counts too */
  def isOverThree: Boolean = desk.isOverThree(window.width)

  /** Of a hidden window that of before its `show`. A monitor that goes makes it a plain window at the next `Glfw.poll`. */
  def spread: WindowSpread = {
    if (!window.isFullScreen) WindowSpread.Window
    else if (window.monitorsCovered == 3) WindowSpread.Three
    else WindowSpread.Monitor
  }

  /** `Three` where it cannot be is `Monitor`; without a monitor nothing happens. */
  def spread_=(asked: WindowSpread): Unit = {
    // a mode or a place that has changed is told by nobody
    ask()
    asked match {
      case WindowSpread.Window => window.leaveFullScreen()
      case _ if current.monitors.isEmpty => ()
      case WindowSpread.Three if current.refusal == null => window.span(current.row)
      case _ => window.fullScreen()
    }
  }

  /** What F11 goes to: from a window to one monitor, to three where they can be, and back to the window.
   *
   * @param takesThree false for a program that has nothing to show on three */
  def next(takesThree: Boolean = true): WindowSpread = {
    ask()
    spread match {
      case WindowSpread.Window => WindowSpread.Monitor
      case WindowSpread.Monitor if takesThree && current.refusal == null => WindowSpread.Three
      case _ => WindowSpread.Window
    }
  }

  /** what a player looks through: one display, or three */
  def displays(rig: MonitorRig): Displays = shown(rig).displays(ArraySeq(area), isOverThree)

  /** [[MonitorRig.displaysAt]] */
  def displaysAt(fovY: Double, rig: MonitorRig, zoom: Double = 1): Displays = shown(rig).displaysAt(fovY, ArraySeq(area), isOverThree, zoom)

  /** in pixels; never empty, though a window that is put away may be */
  def area: DisplayArea = DisplayArea(0, 0, Math.max(window.width, 1), Math.max(window.height, 1))

  /** a driver hides pixels of what lies over all its monitors, and none of a window beside others */
  def shown(rig: MonitorRig): MonitorRig = {
    val isWhole = spread == WindowSpread.Monitor || (desk.isJoined && isOverThree)
    if (isWhole || rig.hiddenPixels == 0) rig else rig.copy(hiddenPixels = 0)
  }

  private def ask(): Unit = {
    changesBefore = window.placeChanges
    val monitors = window.glfw.monitors
    current = new MonitorDesk(monitors, if (monitors.isEmpty) null else window.monitor, window.glfw.canSpan)
  }
}
