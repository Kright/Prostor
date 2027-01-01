package me.kright.prostor.region

/** Whose way it is.
 *
 * @param isForCars whether they drive there every day
 * @param usualWidth of the carriageway or the path, metres, where nobody tells it */
enum StreetKind(val isForCars: Boolean, val usualWidth: Double) derives CanEqual {
  case Motorway extends StreetKind(true, 11)
  case Trunk extends StreetKind(true, 10)
  case Primary extends StreetKind(true, 9)
  case Secondary extends StreetKind(true, 8)
  case Tertiary extends StreetKind(true, 7)
  case Residential extends StreetKind(true, 6)
  /** where feet go before wheels, mostly without a kerb */
  case LivingStreet extends StreetKind(true, 5.5)
  case Service extends StreetKind(true, 3.5)
  case Pedestrian extends StreetKind(false, 6)
  case Track extends StreetKind(false, 3)
  case Cycleway extends StreetKind(false, 2)
  /** a way for feet of its own, in a park or between houses */
  case Footway extends StreetKind(false, 2)
  /** beside a street whose own `sidewalk` is then none: a line of its own */
  case Sidewalk extends StreetKind(false, 2)
  /** over a carriageway, from a sidewalk to a sidewalk */
  case Crossing extends StreetKind(false, 3)
  case Path extends StreetKind(false, 1.2)
  case Steps extends StreetKind(false, 2.5)

  /** metres from kerb to kerb: a street of one way is narrower */
  def usualWidth(isOneWay: Boolean): Double =
    if (isOneWay && isForCars && this != Motorway && this != Trunk) usualWidth * 0.7 else usualWidth

  /** in both directions together, 0 for a path */
  def usualLanes(isOneWay: Boolean): Int = this match {
    case _ if !isForCars => 0
    case Motorway | Trunk => 2
    case Service => 1
    case _ => if (isOneWay) 1 else 2
  }

  def usualSurface: StreetSurface = this match {
    case Path | Track => StreetSurface.Dirt
    case _ => if (isForCars || this == Cycleway) StreetSurface.Asphalt else StreetSurface.PavingStones
  }

  /** whether feet have pavement on both sides of it, where no [[Sidewalk]] is told beside it */
  def usualSidewalk: StreetSides = this match {
    case Motorway | Trunk | Service | LivingStreet => StreetSides.None
    case _ => if (isForCars) StreetSides.Both else StreetSides.None
  }
}
