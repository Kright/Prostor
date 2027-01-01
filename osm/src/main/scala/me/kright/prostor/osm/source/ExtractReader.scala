package me.kright.prostor.osm.source

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer, FlatView}
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Goes through the file twice, and once more for what lies outside of the boxes. */
private[osm] final class ExtractReader(file: PbfFile, frame: GeoFrame, boxes: ArraySeq[GeoBox], workers: SideBySide, told: String => Unit) {

  def read(): MapPiece = {
    val first = through("nodes")(block => readFirst(block))
    val nodes = NodeTable.of(first.map(_.nodes))
    val relations = first.flatMap(_.relations)
    val ofRelations = mutable.LongMap.empty[Unit]
    for (relation <- relations; member <- relation.members if member.of.kind == OsmKind.Way) ofRelations(member.of.number) = ()

    val near = through("ways")(block => {
      val ways = mutable.ArrayBuffer.empty[OsmWay]
      block.ways((id, refs, count) => reaches(nodes, refs, count))(way => if (ofRelations.contains(way.id) || FeatureTags.isWayRead(way)) ways += way.copy(tags = FeatureTags.useful(way.tags)))
      ways.toArray
    }).flatten

    // of a lake or a wood that is cut by the box the other ways are needed too, or its ring does not close
    val known = mutable.LongMap.empty[Unit]
    for (way <- near) known(way.id) = ()
    val touching = relations.filter(_.members.exists(member => member.of.kind == OsmKind.Way && known.contains(member.of.number)))
    val absent = mutable.LongMap.empty[Unit]
    for (relation <- touching; member <- relation.members if member.of.kind == OsmKind.Way && !known.contains(member.of.number)) absent(member.of.number) = ()
    val farWays = if (absent.isEmpty) Array.empty[OsmWay] else through("shores beyond the place")(block => {
      val ways = mutable.ArrayBuffer.empty[OsmWay]
      block.ways((id, _, _) => absent.contains(id))(way => ways += way.copy(tags = Map.empty))
      ways.toArray
    }).flatten

    val ways = near ++ farWays
    val farIds = mutable.LongMap.empty[Unit]
    for (way <- ways; node <- way.nodes if !nodes.contains(node)) farIds(node) = ()
    val far = if (farIds.isEmpty) Array.empty[NodeTable] else through("what goes on beyond the place")(block => nodesOf(block)((id, _) => farIds.contains(id))((_, _, _) => ()))
    new MapPiece(nodes, NodeTable.of(far), first.flatMap(_.spots), ways, touching)
  }

  private def readFirst(block: PbfBlock): FirstPass = {
    val spots = mutable.ArrayBuffer.empty[MapSpot]
    val nodes = nodesOf(block)((_, place) => boxes.exists(_.contains(place))) { (id, place, tags) =>
      val all = tags()
      if (all.nonEmpty && MapKinds.spot(all) != null) spots += MapSpot(OsmId(OsmKind.Node, id), Jts.rounded(place), FeatureTags.useful(all))
    }
    val relations = mutable.ArrayBuffer.empty[OsmRelation]
    block.relations(FeatureTags.isRelationRead)(relations += _)
    new FirstPass(nodes, spots.toArray, relations.toArray)
  }

  private def nodesOf(block: PbfBlock)(isWanted: (Long, GeoPoint) => Boolean)(also: (Long, GroundPoint, () => Map[String, String]) => Unit): NodeTable = {
    val ids = mutable.ArrayBuilder.make[Long]
    val places = FlatBuffer[GroundPoint]()
    block.nodes { (id, latitude, longitude, tags) =>
      val onEarth = GeoPoint(Math.toRadians(latitude), Math.toRadians(longitude))
      if (isWanted(id, onEarth)) {
        val place = frame.toGround(onEarth)
        ids += id
        places += place
        also(id, place, tags)
      }
    }
    new NodeTable(ids.result(), FlatArray.from(places: FlatView[GroundPoint]))
  }

  private def reaches(nodes: NodeTable, refs: Array[Long], count: Int): Boolean = {
    var i = 0
    while (i < count && !nodes.contains(refs(i))) i += 1
    i < count
  }

  private def through[T: scala.reflect.ClassTag](what: String)(take: PbfBlock => T): Array[T] = {
    val share = new WorkShare(s"${file.path.getFileName}: $what", file.blocks, told)
    workers.map(file.blocks) { i =>
      val result = take(file.block(i))
      share.advance()
      result
    }
  }
}


private final class FirstPass(val nodes: NodeTable, val spots: Array[MapSpot], val relations: Array[OsmRelation])


/** Tells a person how far a work of many pieces is, at each fifth of it; by any thread. */
private[osm] final class WorkShare(what: String, count: Int, told: String => Unit) {
  private val done = new java.util.concurrent.atomic.AtomicInteger

  def advance(): Unit = {
    val now = done.incrementAndGet()
    if (now * 5L / count > (now - 1) * 5L / count) told(s"$what, ${now * 100L / count} %")
  }
}
