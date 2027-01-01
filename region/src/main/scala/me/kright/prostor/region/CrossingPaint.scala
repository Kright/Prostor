package me.kright.prostor.region

/** How it is painted where feet cross a street. */
enum CrossingPaint derives CanEqual {
  case Unmarked
  /** bars along the street */
  case Zebra
  /** two lines across it */
  case Lines
  /** two rows of short bars across it */
  case Dots
  /** another paving and no paint */
  case Surface
}


object CrossingPaint {
  given CanEqual[CrossingPaint | Null, CrossingPaint | Null] = CanEqual.derived
}
