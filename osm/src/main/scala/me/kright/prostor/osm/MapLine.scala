package me.kright.prostor.osm

import me.kright.prostor.region.*


/** @param nodes ids of its points, by which lines meet */
final case class MapLine(id: OsmId, line: GroundLine, nodes: Array[Long], tags: Map[String, String]) {
  require(nodes.length == line.points.size, s"$id: ${nodes.length} nodes of ${line.points.size} points")
}
