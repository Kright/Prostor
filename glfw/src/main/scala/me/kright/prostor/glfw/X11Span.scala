package me.kright.prostor.glfw

/** Full screen over the monitors inside of `place`, by EWMH, until it is closed. The window manager keeps a plain window off the panels
 * though it has no border, and the compositor copies it at a pace of its own; GLFW asks both for one monitor only. Where Xinerama is off the
 * panels stay: asked without the numbers of the monitors, the window manager would take one of them.
 *
 * @param window of GLFW */
private[glfw] final class X11Span(window: Long, place: GlfwWindowPlace) extends AutoCloseable {
  private val x11 = new X11Library

  private val screens = x11.screens().filter { screen =>
    screen.x >= place.x && screen.y >= place.y && screen.x + screen.width <= place.x + place.width && screen.y + screen.height <= place.y + place.height
  }
  if (screens.nonEmpty) {
    x11.ask(window, "_NET_WM_FULLSCREEN_MONITORS",
      screens.minBy(_.y).number,
      screens.maxBy(screen => screen.y + screen.height).number,
      screens.minBy(_.x).number,
      screens.maxBy(screen => screen.x + screen.width).number,
      X11Span.fromApplication)
    X11Span.changeState(x11, window, X11Span.add)
  }
  x11.setProperty(window, "_NET_WM_BYPASS_COMPOSITOR", 1L)

  override def close(): Unit = {
    X11Span.changeState(x11, window, X11Span.remove)
    x11.setProperty(window, "_NET_WM_BYPASS_COMPOSITOR", null)
  }
}


private[glfw] object X11Span {
  inline val remove = 0L
  private inline val add = 1L
  private inline val fromApplication = 1L

  /** @param change to add the state of full screen or to remove it */
  def changeState(x11: X11Library, window: Long, change: Long): Unit =
    x11.ask(window, "_NET_WM_STATE", change, x11.atom("_NET_WM_STATE_FULLSCREEN"), 0L, fromApplication, 0L)
}
