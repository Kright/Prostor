package me.kright.prostor.monitors

/** Through how many monitors a window is looked. */
enum MonitorCount derives CanEqual {
  /** three while the window lies over three, else one */
  case Auto
  case One
  case Three
}


object MonitorCount {
  /** as a file has it */
  def named(name: String): Option[MonitorCount] = values.find(_.toString == name)
}
