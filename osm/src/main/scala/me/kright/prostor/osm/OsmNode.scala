package me.kright.prostor.osm

import me.kright.prostor.region.*


final case class OsmNode(id: Long, place: GeoPoint, tags: Map[String, String]) derives CanEqual
