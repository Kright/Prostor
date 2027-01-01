package me.kright.prostor.osm.source

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*
import org.locationtech.jts.geom.util.GeometryFixer
import org.locationtech.jts.geom.{Geometry, Polygon}
import org.locationtech.jts.operation.overlayng.OverlayNG

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Relations go before ways: a house that is a relation is not told again by its outline.
 *
 * @param placeOf of a node, null if it is not there
 * @param wayOf   the same for a way */
private[osm] final class FeatureMaker(placeOf: Long => GroundPoint | Null, wayOf: Long => OsmWay | Null) {
  private val lines = ArraySeq.newBuilder[MapLine]
  private val areas = ArraySeq.newBuilder[MapArea]
  private val coastLines = ArraySeq.newBuilder[MapLine]
  private val outlinesOfRelations = mutable.LongMap.empty[Unit]
  /** a way without its nodes, a ring that does not close */
  val broken: mutable.HashSet[OsmId] = mutable.HashSet.empty[OsmId]

  def add(way: OsmWay): Unit = {
    val tags = way.tags
    val isCoast = Coast.isCoast(tags)
    val isArea = way.isClosed && FeatureTags.areArea(tags) && !(outlinesOfRelations.contains(way.id) && MapKinds.isBuilding(tags))
    val isLine = FeatureTags.areLine(tags, way.isClosed)
    if (isCoast || isArea || isLine) {
      val line = lineOf(way)
      if (line == null) broken += OsmId(OsmKind.Way, way.id) else {
        if (isCoast) coastLines += line
        if (isLine) lines += line
        if (isArea) addArea(line.id, tags, Jts.union(polygons(line.line.points)))
      }
    }
  }

  def add(relation: OsmRelation): Unit = {
    if (FeatureTags.isRelationRead(relation.tags)) {
      val (inner, outer) = relation.members.filter(_.of.kind == OsmKind.Way).partition(_.role == "inner")
      if (MapKinds.isBuilding(relation.tags)) for (member <- outer) outlinesOfRelations(member.of.number) = ()
      val (outlines, holes) = (new RingJoiner(outer.flatMap(nodesOf)), new RingJoiner(inner.flatMap(nodesOf)))
      val id = OsmId(OsmKind.Relation, relation.id)
      if (outlines.rings.isEmpty) broken += id else {
        if (outlines.isOpen || holes.isOpen) broken += id
        val whole = Jts.union(outlines.rings.flatMap(ring => polygons(placesOf(ring))))
        val cut = Jts.union(holes.rings.flatMap(ring => polygons(placesOf(ring))))
        addArea(id, relation.tags, if (cut.isEmpty) whole else Jts.overlay(whole, cut, OverlayNG.DIFFERENCE))
      }
    }
  }

  /** without spots, which a [[MapPiece]] has ready, and without the sea, for that [[Coast]] needs all of the coast */
  def result: MapFeatures = new MapFeatures(ArraySeq.empty, lines.result(), areas.result(), broken.size)

  def coasts: ArraySeq[MapLine] = coastLines.result()

  private def addArea(id: OsmId, tags: Map[String, String], geometry: Geometry): Unit = {
    val shapes = GroundShape.of(geometry)
    if (shapes.isEmpty) broken += id
    val (useful, area) = (FeatureTags.useful(tags), shapes.map(_.area).sum)
    for (shape <- shapes) areas += MapArea(id, shape, area, useful)
  }

  /** of a member that is there */
  private def nodesOf(member: OsmMember): Option[ArraySeq[Long]] = {
    val way = wayOf(member.of.number)
    if (way == null) None else Some(way.nodes)
  }

  private def placesOf(ring: ArraySeq[Long]): FlatArray[GroundPoint] = placed(ring).points.to(FlatArray)

  /** null if less than two of its nodes are there or they are in one place */
  private def lineOf(way: OsmWay): MapLine | Null = {
    val line = placed(way.nodes)
    if (line.points.size < 2 || line.points.size < way.nodes.length / 2) null
    else MapLine(OsmId(OsmKind.Way, way.id), new GroundLine(line.points.to(FlatArray)), line.nodes.toArray, FeatureTags.useful(way.tags))
  }

  private def placed(ids: ArraySeq[Long]): (points: mutable.ArrayBuffer[GroundPoint], nodes: mutable.ArrayBuffer[Long]) = {
    val (points, nodes) = (new mutable.ArrayBuffer[GroundPoint](ids.length), new mutable.ArrayBuffer[Long](ids.length))
    for (id <- ids) {
      val exact = placeOf(id)
      if (exact != null) {
        val place = Jts.rounded(exact)
        if (points.isEmpty || points.last != place) {
          points += place
          nodes += id
        }
      }
    }
    (points, nodes)
  }

  /** @param ring its first point again at the end
   * @return what is right of it, if it crosses itself */
  private def polygons(ring: FlatArray[GroundPoint]): ArraySeq[Polygon] =
    if (ring.size < 4 || ring(0) != ring(ring.size - 1)) ArraySeq.empty else {
      val polygon = Jts.factory.createPolygon(Jts.coordinates(ring, isRing = false)).nn
      if (polygon.isValid) ArraySeq(polygon) else GroundShape.of(GeometryFixer.fix(polygon).nn).map(_.toJts)
    }
}


/** Ways of a border, put end to end. */
private[osm] final class RingJoiner(ways: ArraySeq[ArraySeq[Long]]) {
  private var hasLost = false
  /** each with its first node again at the end */
  val rings: ArraySeq[ArraySeq[Long]] = join()

  /** some way was not of any ring */
  def isOpen: Boolean = hasLost

  private def join(): ArraySeq[ArraySeq[Long]] = {
    val (closed, open) = ways.filter(_.length > 1).partition(way => way.head == way.last)
    val rings = ArraySeq.newBuilder[ArraySeq[Long]]
    rings ++= closed
    val left = mutable.LinkedHashSet.from(open.indices)
    val byEnd = mutable.LongMap.empty[Vector[Int]]
    for (i <- open.indices; end <- Vector(open(i).head, open(i).last)) byEnd(end) = byEnd.getOrElse(end, Vector.empty) :+ i
    while (left.nonEmpty) {
      val first = left.head
      left -= first
      val ring = mutable.ArrayBuffer.from(open(first))
      var isGoing = true
      while (isGoing && ring.head != ring.last) {
        val next = byEnd(ring.last).find(left.contains)
        isGoing = next.nonEmpty
        for (i <- next) {
          left -= i
          ring ++= (if (open(i).head == ring.last) open(i) else open(i).reverse).tail
        }
      }
      if (ring.head == ring.last) rings += ArraySeq.from(ring) else hasLost = true
    }
    rings.result()
  }
}
