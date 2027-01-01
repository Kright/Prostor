package me.kright.prostor.osm

import me.kright.prostor.region.*


final case class MapSpot(id: OsmId, place: GroundPoint, tags: Map[String, String]) derives CanEqual
