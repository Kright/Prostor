package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*

import java.io.IOException
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** A rectangle of the Earth that is a city: metres from its middle to the east and the west, to the north and the south.
 *
 * @param file the map it comes from, null to fetch it */
final case class Place(name: String, middle: GeoPoint, halfX: Double, halfZ: Double, file: Path | Null = null) {
  require(halfX > 0 && halfZ > 0 && halfX <= Place.most / 2 && halfZ <= Place.most / 2, s"$name: a place is up to ${Place.most / 1000} km wide, not ${halfX * 2} x ${halfZ * 2} m")

  def frame: GeoFrame = new GeoFrame(middle)

  /** all that it touches: where a border lies in a cell all of the cell is there */
  def cells: CellRange = CellRange.around(-halfX, -halfZ, Math.nextDown(halfX), Math.nextDown(halfZ), RegionCell.side)

  def squareKilometres: Double = halfX * halfZ * 4e-6
}


object Place {
  given CanEqual[Place, Place] = CanEqual.derived

  /** metres along a side */
  val most: Double = 300_000

  /** @param middle is taken to 1e-5 degrees, a metre, so that who names it anew finds what was fetched */
  def around(name: String, middle: GeoPoint, size: Double): Place = Place(name, steady(middle), size / 2, size / 2)

  /** Too large a box is an [[OsmException]]. */
  def of(name: String, box: GeoBox, file: Path | Null = null): Place = {
    val middle = steady(box.middle)
    // by degrees: seen from its middle a box around half of the Earth would be small again
    val (wide, high) = box.metres
    if (wide > most || high > most)
      throw new OsmException(f"$name is ${wide / 1000}%.0f km from west to east and ${high / 1000}%.0f km from north to south: a place is up to ${most / 1000}%.0f km along a side, take a smaller one")
    val frame = new GeoFrame(middle)
    val corners = for (latitude <- Vector(box.south, box.north); longitude <- Vector(box.west, box.east)) yield frame.toGround(GeoPoint(latitude, longitude))
    // it is asked for as wide as it is in its middle, and not as at its longer side
    // the Earth is flat, by which a large box may be some metres more
    def half(side: GroundPoint => Double): Double = Math.min(corners.map(corner => Math.abs(side(corner))).sum / 4, most / 2)
    Place(name, middle, halfX = half(_.x), halfZ = half(_.z), file)
  }

  /** What a person writes or copies. What is wrong in it is said by an [[OsmException]].
   *
   * @param text a name of [[Places]]; one of [[Cities]], `Köln` or `Paris, US`, of which the largest is taken; `50.0865,14.4114`; a link of openstreetmap.org; `14.39,50.07,14.43,50.09`, a box as its page "Export" has it: west, south, east, north; or the path of a file with a map
   * @param size metres along a side, for what tells a middle alone
   * @param told a line, if there are more cities of that name */
  def read(text: String, size: Double = 2000, told: String => Unit = _ => ()): Place = {
    if (!(size >= 100 && size <= most)) throw new OsmException(s"a place is 100 to ${most.toInt} m along a side, not $size")
    val plain = text.trim.nn
    val named = Places.named(plain)
    if (named != null) named
    else if (plain.contains("://") || plain.startsWith("#map=")) ofLink(plain, size)
    else plain.split(',').map(_.trim.nn).map(_.toDoubleOption) match {
      case Array(Some(latitude), Some(longitude)) => around(plain, geoPoint(latitude, longitude, plain), size)
      case Array(Some(west), Some(south), Some(east), Some(north)) => of(plain, geoBox(west, south, east, north, plain))
      case _ =>
        val cities = Cities.named(plain)
        if (cities.isEmpty) ofFile(plain) else {
          if (cities.length > 1) told(s"${cities.head.title}; for another of this name write ${listed(cities.slice(1, 4))}")
          cities.head.place(size)
        }
    }
  }

  /** What [[read]] knows and begins so, for a list under a field: `Paris, France` for `par` and `Пар`, the largest city first. */
  def suggest(text: String, most: Int = 6): ArraySeq[String] = {
    val cities = Cities.beginning(text)
    val name = PlainName.of(text)
    val own = Places.all.filter(place => name.nonEmpty && place.name.startsWith(name) && !cities.exists(city => place.equals(city.known)))
    (own.map(_.name) ++ cities.map(_.title)).take(most)
  }

  private val ofMap = """#(?:.*&)?map=[\d.]+/(-?[\d.]+)/(-?[\d.]+)""".r.unanchored
  private val ofBox = """[?&#]bbox=(-?[\d.]+)(?:,|%2C)(-?[\d.]+)(?:,|%2C)(-?[\d.]+)(?:,|%2C)(-?[\d.]+)""".r.unanchored
  private val ofMarker = """[?&]mlat=(-?[\d.]+)&mlon=(-?[\d.]+)""".r.unanchored

  private def ofLink(link: String, size: Double): Place = {
    def number(text: String): Double = text.toDoubleOption.getOrElse(throw new OsmException(s"$link: $text is no number"))
    link match {
      case ofBox(west: String, south: String, east: String, north: String) => of(link, geoBox(number(west), number(south), number(east), number(north), link))
      case ofMarker(latitude: String, longitude: String) => around(link, geoPoint(number(latitude), number(longitude), link), size)
      case ofMap(latitude: String, longitude: String) => around(link, geoPoint(number(latitude), number(longitude), link), size)
      case _ => throw new OsmException(s"$link: a link to a place has #map=15/50.0865/14.4114 at its end; move the map a little and copy the address again")
    }
  }

  private def ofFile(text: String): Place = try {
    val path = Path.of(text)
    if (!Files.isRegularFile(path)) throw new OsmException(s"\"$text\" is not known by name. ${meant(text)}Write latitude and longitude, as 48.8583, 2.2945, or paste a link from openstreetmap.org")
    of(path.getFileName.toString, if (text.endsWith(".pbf")) PbfFile.boxOf(path) else OsmMap.read(path).bounds, path.toAbsolutePath)
  } catch {
    // no path at all, a file that is not packed as its name says, a map with nothing in it
    case e: (IOException | IllegalArgumentException) => throw new OsmException(s"\"$text\" is no place and no file with a map: ${e.getMessage}", e)
  }

  private def meant(text: String): String = {
    val cities = Cities.like(text)
    if (cities.isEmpty) "" else s"Is it ${listed(cities)}? "
  }

  private def listed(cities: ArraySeq[City]): String = cities.map(city => s"\"${city.title}\"").mkString(" or ")

  private def geoPoint(latitude: Double, longitude: Double, text: String): GeoPoint =
    if (Math.abs(latitude) <= 85 && Math.abs(longitude) <= 180) GeoPoint.ofDegrees(latitude, longitude)
    else throw new OsmException(s"$text: the latitude, up to 85 degrees, goes first, then the longitude, up to 180")

  private def geoBox(west: Double, south: Double, east: Double, north: Double, text: String): GeoBox =
    if (west < east && south < north && south >= -85 && north <= 85 && west >= -180 && east <= 180) GeoBox.ofDegrees(south = south, west = west, north = north, east = east)
    else throw new OsmException(s"$text: a box is west,south,east,north in degrees, the lesser before the greater")

  private def steady(middle: GeoPoint): GeoPoint =
    GeoPoint.ofDegrees(Math.rint(middle.latitudeDegrees * 1e5) / 1e5, Math.rint(middle.longitudeDegrees * 1e5) / 1e5)
}
