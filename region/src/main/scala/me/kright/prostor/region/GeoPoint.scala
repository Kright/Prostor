package me.kright.prostor.region

/** A place on the Earth, WGS 84, radians.
 *
 * @param latitude  to the north
 * @param longitude to the east */
final case class GeoPoint(latitude: Double, longitude: Double) derives CanEqual {
  def latitudeDegrees: Double = Math.toDegrees(latitude)

  def longitudeDegrees: Double = Math.toDegrees(longitude)
}


object GeoPoint {
  def ofDegrees(latitude: Double, longitude: Double): GeoPoint = {
    require(Math.abs(latitude) <= 85 && Math.abs(longitude) <= 180, s"a latitude is within 85 degrees and a longitude within 180, not $latitude, $longitude")
    GeoPoint(Math.toRadians(latitude), Math.toRadians(longitude))
  }
}
