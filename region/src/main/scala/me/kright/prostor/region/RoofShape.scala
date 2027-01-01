package me.kright.prostor.region

enum RoofShape derives CanEqual {
  case Flat
  /** one slope */
  case Skillion
  /** two slopes with a ridge between them, and gables */
  case Gabled
  /** gables cut off at the top */
  case HalfHipped
  /** a slope on every side, the ridge shorter than the house */
  case Hipped
  /** all sides to one point */
  case Pyramidal
  /** gabled, each slope steeper below */
  case Gambrel
  /** hipped, each slope steep below and nearly flat above */
  case Mansard
  case Dome, Onion
  /** a barrel */
  case Round
  /** short slopes in a row, as over a factory */
  case Sawtooth
}
