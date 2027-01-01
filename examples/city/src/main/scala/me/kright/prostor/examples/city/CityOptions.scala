package me.kright.prostor.examples.city

import me.kright.prostor.osm.{OsmException, Place, Places}

import scala.collection.immutable.ArraySeq

/** What the command line says: words `name=value`.
 *
 * @param view      one of [[CityViews.names]] or of the [[CityViews.form]], null for the flight round the city
 * @param isRefresh the map is fetched anew */
final case class CityOptions(place: Place, hour: Double, day: Int, clouds: Double, view: String | Null, isCount: Boolean, isRefresh: Boolean, showsMenu: Boolean, width: Int, height: Int)


object CityOptions {
  val usage: String =
    s"""at=prague            a name: ${Places.all.map(_.name).mkString(", ")}; 50.0865,14.4114; a link of openstreetmap.org; west,south,east,north; a file .osm
       |size=2000            metres along a side, for a place that is a point
       |hour=8.6   day=172   of the sun of the place, 12 is noon; the day of the year
       |view=above           ${CityViews.names.mkString(", ")}, or ${CityViews.form}
       |clouds=0.12          0 to 1
       |window=1600x900      or the picture of a run without a window
       |menu                 it is open at the start
       |refresh              the map as it is today: it is fetched anew, though it is on the disk
       |count                tells what the map has, without a picture""".stripMargin

  /** @throws OsmException that says in words what is wrong */
  def read(words: Seq[String]): CityOptions = {
    val values = words.map(_.split("=", 2)).map(word => word(0) -> word.lift(1).getOrElse("")).toMap
    for (unknown <- values.keys.find(!known.contains(_))) throw new OsmException(s"$unknown is no option; there are\n$usage")

    def number(name: String, usual: Double, least: Double, most: Double): Double = values.get(name).fold(usual) { text =>
      text.toDoubleOption.filter(value => value >= least && value <= most).getOrElse(throw new OsmException(s"$name=$text: a number from $least to $most"))
    }

    val view = values.get("view").orNull
    if (view != null && !CityViews.isView(view)) throw new OsmException(s"view=$view: there are ${CityViews.names.mkString(", ")}, or ${CityViews.form}")
    val window = values.getOrElse("window", "1600x900").split('x').flatMap(_.toIntOption)
    if (window.length != 2) throw new OsmException(s"window=${values("window")}: as 1600x900")
    CityOptions(Place.read(values.getOrElse("at", "prague"), size = number("size", 2000, 100, Place.most)), hour = number("hour", 8.6, 0, 24), day = number("day", 172, 1, 366).toInt,
      clouds = number("clouds", 0.12, 0, 1), view, isCount = values.contains("count"), isRefresh = values.contains("refresh"), showsMenu = values.contains("menu"), window(0), window(1))
  }

  private val known = ArraySeq("at", "size", "hour", "day", "clouds", "view", "window", "menu", "refresh", "count")
}
