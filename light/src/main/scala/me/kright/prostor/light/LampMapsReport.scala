package me.kright.prostor.light

/** What did not fit into the budgets of [[LampShadows]], after the last `plan`. */
final class LampMapsReport {
  /** MB with which each lamp would have the map its distance asks for */
  var wanted = 0.0
  /** lamps whose maps are smaller than that */
  var smaller = 0
  /** they shine through walls */
  var withoutMap = 0
  /** lamps whose map is to be drawn, in a later frame */
  var waiting = 0
  /** frames the longest of them has waited */
  var latest = 0
}
