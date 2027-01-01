package me.kright.prostor.osm.source

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import scala.collection.mutable
import scala.reflect.ClassTag

/** What a map has in and around a place, whole, so that a lake that only reaches into it comes with all its shores: nodes as places on the ground, and nothing that is not read here.
 *
 * @param nodes all in the box that was asked for
 * @param far   those outside that a way or a lake goes on to */
private[osm] final class MapPiece(val nodes: NodeTable, val far: NodeTable, val spots: Array[MapSpot], val ways: Array[OsmWay], val relations: Array[OsmRelation]) {
  private val waysById = mutable.LongMap.empty[OsmWay]
  for (way <- ways) waysById(way.id) = way

  def way(id: Long): OsmWay | Null = waysById.getOrNull(id)

  /** no way has a point there */
  def isEmptyIn(cells: CellRange): Boolean = !ways.exists(_.nodes.exists { node =>
    val at = nodes.place(node)
    at != null && cells.contains(at.x, at.z)
  })

  def place(node: Long): GroundPoint | Null = {
    val near = nodes.place(node)
    if (near != null) near else far.place(node)
  }
}


private[osm] object MapPiece {
  def of(map: OsmMap, frame: GeoFrame): MapPiece = {
    val relations = map.relations.filter(relation => FeatureTags.isRelationRead(relation.tags))
    val members = relations.iterator.flatMap(_.members).filter(_.of.kind == OsmKind.Way).map(_.of.number).toSet
    val spots = for (node <- map.nodes if node.tags.nonEmpty && MapKinds.spot(node.tags) != null) yield MapSpot(OsmId(OsmKind.Node, node.id), Jts.rounded(frame.toGround(node.place)), FeatureTags.useful(node.tags))
    val ways = for (way <- map.ways if FeatureTags.isWayRead(way) || members.contains(way.id)) yield way.copy(tags = FeatureTags.useful(way.tags))
    new MapPiece(NodeTable.of(map.nodes.iterator.distinctBy(_.id).map(node => node.id -> frame.toGround(node.place))), NodeTable.empty, spots.toArray, ways.toArray, relations.toArray)
  }

  /** pieces that lie beside each other: what is in several of them is there once */
  def together(pieces: Array[MapPiece]): MapPiece =
    if (pieces.length == 1) pieces(0) else {
      def nodes(of: MapPiece => NodeTable): NodeTable =
        NodeTable.of(pieces.iterator.map(of).flatMap(table => table.ids.indices.iterator.map(i => table.ids(i) -> table.places(i))).distinctBy(_(0)))

      // a shore that is told by one piece with its tags may be in another for its nodes alone
      def ways(isTagged: Boolean): Iterator[OsmWay] = pieces.iterator.flatMap(_.ways.iterator).filter(_.tags.nonEmpty == isTagged)

      def once[T: ClassTag](of: MapPiece => Array[T])(id: T => Any): Array[T] = pieces.iterator.flatMap(of(_).iterator).distinctBy(id).toArray

      new MapPiece(nodes(_.nodes), nodes(_.far), once(_.spots)(_.id), (ways(isTagged = true) ++ ways(isTagged = false)).distinctBy(_.id).toArray, once(_.relations)(_.id))
    }
}
