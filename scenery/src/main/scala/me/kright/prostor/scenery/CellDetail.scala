package me.kright.prostor.scenery

/** How much of a cell is made: all of it around the eye, bodies and main streets farther on, a small mesh for the whole city at once. */
enum CellDetail derives CanEqual {
  case Near, Middle, Far
}
