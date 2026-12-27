package me.kright.prostor.light

/** What lamps give by direction, by their numbers: [[LampMaps]] finds by it which are the brightest in a precise box. A [[Lighting]] is one of its lamps. */
trait LampCandela {
  /** cd with all that dims the lamp now, 0 for one that is out
   *
   * @param toX of a unit vector of the world from the lamp, as the others */
  def candela(number: Int, toX: Double, toY: Double, toZ: Double): Double
}
