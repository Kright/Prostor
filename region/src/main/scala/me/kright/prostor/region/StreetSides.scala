package me.kright.prostor.region

/** Of a line, as one goes along it. */
enum StreetSides(val hasLeft: Boolean, val hasRight: Boolean) derives CanEqual {
  case None extends StreetSides(false, false)
  case Left extends StreetSides(true, false)
  case Right extends StreetSides(false, true)
  case Both extends StreetSides(true, true)
}


object StreetSides {
  def of(hasLeft: Boolean, hasRight: Boolean): StreetSides =
    if (hasLeft && hasRight) Both else if (hasLeft) Left else if (hasRight) Right else None
}
