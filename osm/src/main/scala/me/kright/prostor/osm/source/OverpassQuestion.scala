package me.kright.prostor.osm.source

import me.kright.prostor.region.GeoBox

import scala.collection.immutable.ArraySeq

/** What a server of Overpass is asked, in its language. */
private[osm] object OverpassQuestion {
  // what [[FeatureTags]] and the kinds read
  private val read = ArraySeq("nwr[building]", "nwr[\"building:part\"]", "way[highway]", "node[highway]", "relation[highway]", "nwr[\"area:highway\"]", "way[railway]", "node[railway]", "nwr[natural]", "nwr[landuse]", "nwr[leisure]",
    "nwr[waterway]", "nwr[water]", "nwr[amenity]", "nwr[barrier]", "nwr[man_made]", "nwr[historic]", "node[tourism]", "node[entrance]", "nwr[place=square]", "nwr[public_transport=platform]")

  /** for all that the module understands: what has a point in the box, and what holds all of it, a wood or a lake without a shore in sight */
  def ofMap(box: GeoBox): String = {
    val around = ArraySeq("natural\"~\"^(water|wood|scrub|heath|grassland|sand|bare_rock|scree|glacier|wetland)$", "landuse\"~\".").flatMap(tag => ArraySeq("way", "rel").map(kind => s"$kind(pivot.a)[\"$tag\"]"))
    of(box, read.map(what => s"$what(${box.degrees})") ++ around)
  }

  /** for things whole, with all their nodes
   *
   * @param things among them `pivot.a` is what holds the middle of the box
   * @param after  more questions, each with its `out` */
  def of(box: GeoBox, things: ArraySeq[String], after: String = ""): String = {
    val middle = String.format(java.util.Locale.ROOT, "%.7f,%.7f", box.middle.latitudeDegrees, box.middle.longitudeDegrees)
    s"[out:json][timeout:180][maxsize:1073741824];is_in($middle)->.a;(${things.mkString("", ";", ";")});out body;>;out skel qt;$after"
  }
}
