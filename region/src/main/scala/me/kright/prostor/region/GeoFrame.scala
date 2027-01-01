package me.kright.prostor.region

import me.kright.gametools.pga3d.Pga3dVector

import scala.collection.immutable.ArraySeq

/** Metres around a place on the Earth: x to the east, z to the south, as the sky of Prostor has them. It is the plane that touches the Earth there, seen from straight above, so 10 km from `middle` a place
 * lies 4 mm too near and at 25 km 7 cm; north is that of `middle`, 10 km to the east of it, at a latitude of 50 degrees, a meridian leans by 0.1 degrees. */
final class GeoFrame(val middle: GeoPoint) {
  private val origin = GeoFrame.onEarth(middle)
  private val (east, up) = {
    val (sinLatitude, cosLatitude) = (Math.sin(middle.latitude), Math.cos(middle.latitude))
    val (sinLongitude, cosLongitude) = (Math.sin(middle.longitude), Math.cos(middle.longitude))
    (Pga3dVector(-sinLongitude, cosLongitude, 0), Pga3dVector(cosLatitude * cosLongitude, cosLatitude * sinLongitude, sinLatitude))
  }
  private val south = Pga3dVector.crossRightHanded(east, up)

  def toGround(point: GeoPoint): GroundPoint = {
    val from = GeoFrame.onEarth(point) - origin
    GroundPoint(from.antiDotI(east), from.antiDotI(south))
  }

  def toEarth(point: GroundPoint): GeoPoint = {
    val from = origin + east * point.x + south * point.z
    // down from the plane to the ellipsoid, which is a unit ball once its axes are measured by their lengths
    val stretch = GeoFrame.equator / GeoFrame.pole
    val (place, way) = (from.copy(z = from.z * stretch), up.copy(z = up.z * stretch))
    val (a, halfB, c) = (way.antiDotI(way), place.antiDotI(way), place.antiDotI(place) - GeoFrame.equator * GeoFrame.equator)
    val lift = -c / (halfB + Math.sqrt(halfB * halfB - a * c))
    val at = from + up * lift
    GeoPoint(Math.atan2(at.z, (1 - GeoFrame.flatness) * Math.hypot(at.x, at.y)), Math.atan2(at.y, at.x))
  }

  /** which holds the whole of a rectangle of the ground; two of them if the 180th meridian goes through it */
  def boxesAround(west: Double, north: Double, east: Double, south: Double): ArraySeq[GeoBox] = {
    val points = for (x <- ArraySeq(west, (west + east) / 2, east); z <- ArraySeq(north, (north + south) / 2, south)) yield toEarth(GroundPoint(x, z))
    // longitudes go on over the meridian, as seen from the middle
    val box = GeoBox.around(points.map(point => point.copy(longitude = middle.longitude + Math.IEEEremainder(point.longitude - middle.longitude, 2 * Math.PI))))
    if (box.east > Math.PI) ArraySeq(box.copy(east = Math.PI), box.copy(west = -Math.PI, east = box.east - 2 * Math.PI))
    else if (box.west < -Math.PI) ArraySeq(box.copy(west = box.west + 2 * Math.PI, east = Math.PI), box.copy(west = -Math.PI))
    else ArraySeq(box)
  }
}


object GeoFrame {
  // WGS 84
  private val equator = 6_378_137.0
  private val pole = equator * (1 - 1 / 298.257223563)
  private val flatness = 1 - pole * pole / (equator * equator)

  /** from the middle of the Earth, z to the north pole, x to Greenwich */
  private def onEarth(point: GeoPoint): Pga3dVector = {
    val sinLatitude = Math.sin(point.latitude)
    val radius = equator / Math.sqrt(1 - flatness * sinLatitude * sinLatitude)
    val fromAxis = radius * Math.cos(point.latitude)
    Pga3dVector(fromAxis * Math.cos(point.longitude), fromAxis * Math.sin(point.longitude), (1 - flatness) * radius * sinLatitude)
  }
}
