package me.kright.prostor.osm

final case class OsmMember(of: OsmId, role: String) derives CanEqual
