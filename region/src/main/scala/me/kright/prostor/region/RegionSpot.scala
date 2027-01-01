package me.kright.prostor.region

/** @param id         that of a node of a street, for what belongs to the street there: a crossing, a light, a sign
 * @param heading    where a bench or a sign looks to, radians from the north over the east; NaN for what suits it, as to the street
 * @param direction  whose light or sign it is, of those who go along the street; null if it is not known: then there is one for each side, and a line to stop at in a one-way street alone
 * @param crossing   as of a [[Street]]
 * @param hasShelter of a stop; null if it is not known, and then some have one
 * @param height     of a tree, metres; 0 for one between young and old
 * @param species    of a tree, by its Latin name or the beginning of it: `Tilia cordata`, `tilia`; empty for what grows there
 * @param leaves     of a tree whose species is not known; null for either
 * @param tags       whatever else its source tells, for a program: nothing here reads them */
final case class RegionSpot(id: Long, place: GroundPoint, kind: SpotKind, heading: Double = Double.NaN, direction: LineDirection | Null = null, crossing: CrossingPaint | Null = null, hasShelter: Boolean | Null = null,
                      height: Double = 0, species: String = "", leaves: LeafKind | Null = null, tags: Map[String, String] = Map.empty) derives CanEqual


object RegionSpot {
  /** What belongs to a street, as a light, a crossing or a stop, stands at a point of its line.
   *
   * @param heading radians from the north over the east; NaN for what suits it */
  def of(place: GroundPoint, kind: SpotKind, heading: Double = Double.NaN): RegionSpot = RegionSpot(RegionId.at(place), Jts.rounded(place), kind, heading)
}
