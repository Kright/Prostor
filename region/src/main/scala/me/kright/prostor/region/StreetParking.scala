package me.kright.prostor.region

/** How cars stand at a kerb.
 *
 * @param width metres of the carriageway that they take */
enum StreetParking(val width: Double) derives CanEqual {
  case Nowhere extends StreetParking(0)
  case Along extends StreetParking(2.1)
  /** with their nose to the kerb */
  case Across extends StreetParking(4.5)
}


object StreetParking {
  given CanEqual[StreetParking | Null, StreetParking | Null] = CanEqual.derived
}
