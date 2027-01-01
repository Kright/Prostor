package me.kright.prostor.osm

import me.kright.prostor.region.*


/** @param wholeArea m² of all of it, before it was cut into cells */
final case class MapArea(id: OsmId, shape: GroundShape, wholeArea: Double, tags: Map[String, String]) {
  def isBuilding: Boolean = MapKinds.isBuilding(tags)

  def isPart: Boolean = MapKinds.isPart(tags)
}
