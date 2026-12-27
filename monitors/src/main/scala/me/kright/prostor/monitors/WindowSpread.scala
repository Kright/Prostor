package me.kright.prostor.monitors

/** How far a window goes over a desk. */
enum WindowSpread derives CanEqual {
  /** a plain one, with others beside it */
  case Window
  /** the whole of one monitor */
  case Monitor
  /** three monitors in a row, as one */
  case Three
}
