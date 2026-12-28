package me.kright.prostor.examples.town

/** @param road     metres between the kerbs
 * @param pavement metres from a kerb to the houses */
enum StreetKind(val road: Double, val pavement: Double) derives CanEqual {
  case Lane extends StreetKind(road = 6.5, pavement = 1.7)
  case Main extends StreetKind(road = 10, pavement = 3.6)
  /** round a square: the road is a part of it */
  case Edge extends StreetKind(road = 0, pavement = 4.5)
  case Avenue extends StreetKind(road = 12, pavement = 6.5)

  def width: Double = road + 2 * pavement
}
