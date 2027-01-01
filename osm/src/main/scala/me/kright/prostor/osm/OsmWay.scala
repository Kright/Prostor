package me.kright.prostor.osm

import scala.collection.immutable.ArraySeq

/** @param nodes their ids; a closed way ends with the one it begins with */
final case class OsmWay(id: Long, nodes: ArraySeq[Long], tags: Map[String, String]) derives CanEqual {
  def isClosed: Boolean = nodes.length > 3 && nodes.head == nodes.last
}
