package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}

/** What of a map is read at all. */
private[osm] object FeatureTags {
  /** of a closed way or a multipolygon: a street that goes in a circle is none */
  def areArea(tags: Map[String, String]): Boolean = {
    if (tags.get("area").contains("no")) return false
    val isStreet = (tags.contains("highway") || tags.contains("barrier")) && !isTold(tags) && !MapKinds.isBuilding(tags) && !tags.contains("area:highway") && !tags.contains("landuse") && !tags.contains("leisure") && !tags.contains("natural")
    !isStreet && (MapKinds.isBuilding(tags) || MapKinds.isPart(tags) || MapKinds.area(tags) != null || MapKinds.water(tags) != null)
  }

  def areLine(tags: Map[String, String], isClosed: Boolean): Boolean =
    (MapKinds.street(tags) != null && !(isTold(tags) && isClosed)) || MapKinds.rail(tags) != null || MapKinds.row(tags) != null || (MapKinds.waterway(tags) != null && !(isTold(tags) && isClosed))

  def isWayRead(way: OsmWay): Boolean = way.tags.nonEmpty && (areLine(way.tags, way.isClosed) || Coast.isCoast(way.tags) || (way.isClosed && areArea(way.tags)))

  def isRelationRead(tags: Map[String, String]): Boolean = tags.get("type").contains("multipolygon") && areArea(tags)

  /** without translations, sources and numbers of other catalogues, a third of the text of a town */
  def useful(tags: Map[String, String]): Map[String, String] =
    if (tags.keysIterator.exists(isUseless)) tags.filterNot((key, _) => isUseless(key)) else tags

  private def isTold(tags: Map[String, String]): Boolean = tags.get("area").contains("yes") || tags.get("type").contains("multipolygon")

  private val useless = Vector("name:", "alt_name", "old_name", "official_name", "source", "wiki", "note", "fixme", "check_date", "contact:", "ref:", "addr:", "website", "url", "phone", "email", "opening_hours", "description", "image", "mapillary", "created_by", "tiger:", "nycdoitt:")

  private def isUseless(key: String): Boolean = useless.exists(key.startsWith) && key != "name:en"
}
