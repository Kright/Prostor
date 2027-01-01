package me.kright.prostor.region

/** Of those who go along a line. */
enum LineDirection derives CanEqual {
  /** as it is drawn */
  case Forward
  case Backward, Both
}


object LineDirection {
  given CanEqual[LineDirection | Null, LineDirection | Null] = CanEqual.derived
}
