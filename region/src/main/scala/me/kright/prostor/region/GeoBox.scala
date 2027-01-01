package me.kright.prostor.region

/** Radians. None goes over the 180th meridian. */
final case class GeoBox(south: Double, west: Double, north: Double, east: Double) derives CanEqual {
  require(south < north && west < east, s"a box goes from the south to the north and from the west to the east, not $degrees")

  def middle: GeoPoint = GeoPoint((south + north) / 2, (west + east) / 2)

  def contains(point: GeoPoint): Boolean = point.latitude >= south && point.latitude <= north && point.longitude >= west && point.longitude <= east

  def contains(other: GeoBox): Boolean = other.south >= south && other.north <= north && other.west >= west && other.east <= east

  /** as wide as in its middle */
  def metres: (wide: Double, high: Double) = (GeoBox.earthRadius * ((east - west) * Math.cos(middle.latitude)), GeoBox.earthRadius * (north - south))

  /** south, west, north, east, as Overpass takes them */
  def degrees: String = String.format(java.util.Locale.ROOT, "%.7f,%.7f,%.7f,%.7f", Math.toDegrees(south), Math.toDegrees(west), Math.toDegrees(north), Math.toDegrees(east)).nn
}


object GeoBox {
  /** metres of a ball: for how large something is, where [[GeoFrame]] tells where it is */
  val earthRadius: Double = 6.371e6

  def ofDegrees(south: Double, west: Double, north: Double, east: Double): GeoBox =
    GeoBox(Math.toRadians(south), Math.toRadians(west), Math.toRadians(north), Math.toRadians(east))

  /** in the order of a table of lands, degrees */
  def ofLand(south: Double, north: Double, west: Double, east: Double): GeoBox = ofDegrees(south = south, west = west, north = north, east = east)

  def around(points: IterableOnce[GeoPoint]): GeoBox = {
    var (south, west, north, east) = (Double.PositiveInfinity, Double.PositiveInfinity, Double.NegativeInfinity, Double.NegativeInfinity)
    for (point <- points.iterator) {
      south = Math.min(south, point.latitude)
      north = Math.max(north, point.latitude)
      west = Math.min(west, point.longitude)
      east = Math.max(east, point.longitude)
    }
    GeoBox(south, west, north, east)
  }
}
