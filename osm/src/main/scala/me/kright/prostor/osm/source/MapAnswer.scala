package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.file.Path
import java.time.LocalDate
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** What a server of Overpass has told of a box of the Earth.
 *
 * @param file as it came
 * @param box  all that was asked for of it is in the file
 * @param day  when it was asked */
private[osm] final case class MapAnswer(file: Path, box: GeoBox, day: LocalDate)


private[osm] object MapAnswer {
  /** The map that several of them tell together, each thing whole and once, though it goes over their borders.
   *
   * What only an older answer has, though it has a point where a newer one was asked, is gone from the map since.
   *
   * @param answers the newest first */
  def together(answers: ArraySeq[MapAnswer]): OsmMap =
    if (answers.length == 1) OsmMap.read(answers(0).file) else {
      val (nodes, ways, relations) = (mutable.LinkedHashMap.empty[Long, OsmNode], mutable.LinkedHashMap.empty[Long, OsmWay], mutable.LinkedHashMap.empty[Long, OsmRelation])
      for (answer <- answers) {
        val map = OsmMap.read(answer.file)
        val newer = answers.filter(_.day.isAfter(answer.day)).map(_.box)

        def isToldAnew(place: GeoPoint): Boolean = newer.exists(_.contains(place))

        def isWayToldAnew(way: OsmWay | Null): Boolean = newer.nonEmpty && way != null && way.nodes.exists { id => val node = map.node(id); node != null && isToldAnew(node.place) }

        // one that comes for the sake of another thing alone comes without its tags
        for (node <- map.nodes) {
          val known = nodes.getOrElse(node.id, null)
          val tags = if (isToldAnew(node.place)) Map.empty[String, String] else node.tags
          if (known == null) nodes(node.id) = node.copy(tags = tags) else if (known.tags.isEmpty && tags.nonEmpty) nodes(node.id) = known.copy(tags = tags)
        }
        for (way <- map.ways if !isWayToldAnew(way)) {
          val known = ways.getOrElse(way.id, null)
          if (known == null || known.tags.isEmpty && way.tags.nonEmpty) ways(way.id) = way
        }
        for (relation <- map.relations if !relations.contains(relation.id) && !relation.members.exists(member => member.of.kind == OsmKind.Way && isWayToldAnew(map.way(member.of.number)))) relations(relation.id) = relation
      }
      new OsmMap(ArraySeq.from(nodes.values), ArraySeq.from(ways.values), ArraySeq.from(relations.values))
    }
}
