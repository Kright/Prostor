package me.kright.prostor.region

/** How a land paints its streets.
 *
 * @param isLeftHand  they drive on the left
 * @param hasYellow   the line between the two directions is a yellow one */
final case class PaintCustom(isLeftHand: Boolean, hasYellow: Boolean)


object PaintCustom {
  /** @param place null for one that is nowhere */
  def at(place: GeoPoint | Null): PaintCustom = {
    val isAmerica = place != null && place.longitudeDegrees < -30 && place.longitudeDegrees > -170
    PaintCustom(DrivingSide.isLeftAt(place), hasYellow = isAmerica)
  }
}
