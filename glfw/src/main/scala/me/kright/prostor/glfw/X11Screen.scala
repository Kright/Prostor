package me.kright.prostor.glfw

/** a monitor by its number in Xinerama */
private[glfw] final case class X11Screen(number: Int, x: Int, y: Int, width: Int, height: Int) derives CanEqual
