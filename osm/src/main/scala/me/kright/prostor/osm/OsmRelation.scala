package me.kright.prostor.osm

import scala.collection.immutable.ArraySeq

final case class OsmRelation(id: Long, members: ArraySeq[OsmMember], tags: Map[String, String]) derives CanEqual
