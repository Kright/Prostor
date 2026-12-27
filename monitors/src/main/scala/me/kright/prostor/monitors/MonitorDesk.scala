package me.kright.prostor.monitors

import me.kright.prostor.glfw.GlfwMonitor

import scala.collection.immutable.ArraySeq

/** The monitors of a desk at the moment they were asked, and which of them are the three that a window may lie over: alike in pixels, side by side without a gap, their tops at one
 * height. A fourth one elsewhere is left alone. No window is needed, so any desk can be tried in a test.
 *
 * @param monitors from left to right, as `Glfw.monitors`
 * @param own      the one that the window is on; null where there is none
 * @param canSpan  `Glfw.canSpan` */
final class MonitorDesk(val monitors: ArraySeq[GlfwMonitor], val own: GlfwMonitor | Null, canSpan: Boolean = true) {
  /** some systems name one place twice, for monitors that show the same */
  private val places = monitors.distinctBy(monitor => (monitor.x, monitor.y, monitor.width, monitor.height))

  private val rows: ArraySeq[ArraySeq[GlfwMonitor]] = for {
    left <- places
    middle <- places if MonitorDesk.meet(left, middle)
    right <- places if MonitorDesk.meet(middle, right)
  } yield ArraySeq(left, middle, right)

  /** left, middle and right; empty if there are no such three, or it is not known which */
  val row: ArraySeq[GlfwMonitor] = if (rows.size == 1) rows(0) else ArraySeq.empty

  /** whether the monitor of the window is three that the driver joins, as NVIDIA Surround and AMD Eyefinity do: full screen lies over all three then */
  val isJoined: Boolean = own != null && MonitorDesk.isJoined(own)

  /** why no window goes over three monitors by [[row]], in words for a player; null if one may */
  val refusal: String | Null = {
    if (isJoined) "the driver joins the three monitors into one: full screen is on all of them"
    else if (places.size < 3) s"three monitors in a row are needed, and there ${MonitorDesk.countOf(places.size)}"
    else if (rows.size > 1) s"${places.size} monitors stand in a row, and it is not known which three are meant"
    else if (rows.isEmpty && places.size > 3) s"no three of the ${places.size} monitors are alike and stand side by side at one height"
    else if (rows.isEmpty && places.map(monitor => (monitor.width, monitor.height)).distinct.size > 1)
      s"the three monitors have to be of one size, and they are ${places.map(monitor => s"${monitor.width}x${monitor.height}").mkString(", ")}"
    else if (rows.isEmpty) "the three monitors do not stand side by side at one height: the settings of the system, where displays are arranged, can put them so"
    else if (!canSpan) "Wayland lets no window lie over several monitors: log in with a session of X11"
    else null
  }

  /** one of the three, or the own one: whose size and numbers count */
  private val middle: GlfwMonitor | Null = if (own != null && row.contains(own)) row(1) else own

  /** what [[own]] is called; null where there is none */
  val ownName: String | Null = if (own == null) null else nameOf(own)

  /** Under which names the numbers of a player are looked for: they are kept under the first. The three have one, that of the middle, whichever of them the window is on. Empty without monitors. */
  val names: ArraySeq[String] = {
    if (middle == null) ArraySeq.empty
    else if (row.contains(middle)) ArraySeq(1, 0, 2).map(i => nameOf(row(i)))
    else ArraySeq(nameOf(middle))
  }

  /** @param width of a window, in pixels
   * @return whether it can only be one over three monitors: full screen there, or put so by the user */
  def isOverThree(width: Int): Boolean = own != null && {
    if (isJoined) width > 2.5 / 3 * own.width else row.contains(own) && width > 2.5 * own.width
  }

  /** What can be known before a player has told: the width of a monitor, and what a driver hides between those it joins. The rest is that of a usual desk. */
  val guess: MonitorRig = {
    if (middle == null) MonitorRig()
    else {
      val count = if (isJoined) 3 else 1
      val told = middle.widthM / count
      // some tell nothing, a projector tells nonsense
      val rig = if (told > 0.2 && told < 2) MonitorRig(width = told) else MonitorRig()
      val hidden = if (isJoined) MonitorDesk.hiddenBy(middle) else 0
      if (hidden == 0) rig else rig.copy(hiddenPixels = hidden, frame = hidden / 2.0 * rig.width / ((middle.width - 2 * hidden) / 3))
    }
  }

  /** With its size, for on X11 the name is that of the socket; of two alike the right one is the second. */
  def nameOf(monitor: GlfwMonitor): String = {
    val name = MonitorDesk.plainName(monitor)
    val before = monitors.takeWhile(_.handle != monitor.handle).count(MonitorDesk.plainName(_) == name)
    if (before == 0) name else s"$name (${before + 1})"
  }

  /** a line for each: `DP-0: 2560x1440, 27.0 inches` */
  def text: String = monitors.map { monitor =>
    val count = if (MonitorDesk.isJoined(monitor)) 3 else 1
    val inches = Math.hypot(monitor.widthM / count, monitor.heightM) / 0.0254
    val size = if (monitor.widthM > 0.05 && monitor.heightM > 0.05) f"$inches%.1f inches" else "of no told size"
    val joined = if (count == 1) "" else " each, three joined by the driver"
    s"${monitor.name}: ${monitor.width / count}x${monitor.height}, $size$joined"
  }.mkString("\n")
}


object MonitorDesk {
  /** no single one is so wide: 32:9 is 3.6 times as wide as high, three of 4:3 are 4 */
  private def isJoined(monitor: GlfwMonitor): Boolean = monitor.width > 3.8 * monitor.height

  private def meet(left: GlfwMonitor, right: GlfwMonitor): Boolean =
    left.x + left.width == right.x && left.y == right.y && left.width == right.width && left.height == right.height

  private def countOf(number: Int): String = number match {
    case 0 => "is none"
    case 1 => "is one"
    case _ => "are two"
  }

  private def plainName(monitor: GlfwMonitor): String = s"${monitor.name}, ${Math.round(monitor.widthM * 1e3)}x${Math.round(monitor.heightM * 1e3)} mm"

  /** pixels between two pictures, if they are of 16:9: a driver that corrects frames makes the whole wider by them. Other shapes do not tell them from their own */
  private def hiddenBy(joined: GlfwMonitor): Int = {
    val beyond = joined.width - 3 * Math.round(joined.height * 16 / 9.0).toInt
    if (beyond > 0 && beyond < 0.12 * joined.width) beyond / 2 else 0
  }
}
