package me.kright.prostor.osm

import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*

import java.nio.file.Path
import scala.collection.immutable.{ArraySeq, VectorMap}
import scala.collection.mutable

/** A map drawn by hand in metres, for tests: an invented town around a place where there is none. Points of one place are one node, so streets that share a corner meet. */
final class MapSketch(val middle: GeoPoint = GeoPoint.ofDegrees(50, 14)) {
  val frame = new GeoFrame(middle)
  private val nodes = mutable.LinkedHashMap.empty[(Double, Double), OsmNode]
  private val ways = ArraySeq.newBuilder[OsmWay]
  private val relations = ArraySeq.newBuilder[OsmRelation]
  private var lastId = 0L

  /** the id of the node */
  def spot(x: Double, z: Double, tags: (String, String)*): Long = {
    val node = nodes.getOrElse((x, z), OsmNode(next(), frame.toEarth(GroundPoint(x, z)), Map.empty))
    nodes((x, z)) = node.copy(tags = node.tags ++ tags)
    node.id
  }

  /** the id of the way */
  def line(tags: (String, String)*)(points: (Double, Double)*): Long = {
    val id = next()
    ways += OsmWay(id, points.map((x, z) => spot(x, z)).to(ArraySeq), tags.toMap)
    id
  }

  /** the way back to its first point is drawn here */
  def ring(tags: (String, String)*)(points: (Double, Double)*): Long = line(tags*)(points :+ points.head*)

  def box(tags: (String, String)*)(west: Double, north: Double, east: Double, south: Double): Long =
    ring(tags*)((west, north), (west, south), (east, south), (east, north))

  /** @param outer ids of ways, and so `inner` */
  def multipolygon(tags: (String, String)*)(outer: Long*)(inner: Long*): Long = {
    val id = next()
    val members = outer.map(way => OsmMember(OsmId(OsmKind.Way, way), "outer")) ++ inner.map(way => OsmMember(OsmId(OsmKind.Way, way), "inner"))
    relations += OsmRelation(id, members.to(ArraySeq), tags.toMap + ("type" -> "multipolygon"))
    id
  }

  def map: OsmMap = new OsmMap(ArraySeq.from(nodes.values), ways.result(), relations.result())

  /** as if all around it were known up to the margin of the cells */
  def features(cells: CellRange): MapFeatures =
    features(GroundShape.rectangle(cells.west - RegionCell.margin, cells.north - RegionCell.margin, cells.east + RegionCell.margin, cells.south + RegionCell.margin))

  /** all of the map, and the sea of its coast within the box */
  def features(box: GroundShape): MapFeatures = {
    val piece = MapPiece.of(map, frame)
    val maker = new FeatureMaker(piece.place, piece.way)
    piece.relations.foreach(maker.add)
    piece.ways.foreach(maker.add)
    val read = maker.result
    new MapFeatures(ArraySeq.from(piece.spots), read.lines, read.areas ++ Coast.areas(maker.coasts, box), read.leftOut)
  }

  /** On level ground at 0 with the bridges of the map, the water 10 m below. */
  def plans(cells: CellRange): Map[WorldCell, RegionCell] = {
    val reader = new CellReader(UsualWalls.none, MapSketch.ground, BridgeDecks.none, middle)
    val read = cut(cells).map((square, features) => reader.read(square, features)).to(ArraySeq)
    val decks = BridgeDecks.of(read, MapSketch.ground)
    read.map(cell => cell.square -> cell.copy(decks = decks)).to(VectorMap)
  }

  /** as [[OsmRegion.open]] gives a place, with its cells on the disk; no server is asked */
  def region(place: Place, cache: Path): OsmRegion = {
    val store = RegionStore.of(place, cache)
    for ((block, cells) <- ArraySeq.from(cut(place.cells)).groupBy((cell, _) => CellBlock.of(cell))) store.write(block, cells)
    val decks = BridgeDecks.of(ArraySeq.from(plans(place.cells).values), MapSketch.ground)
    new OsmRegion(place, store, MapSketch.ground, _ => decks)
  }

  private def cut(cells: CellRange): Iterator[(WorldCell, MapFeatures)] = {
    val cutter = new CellCutter(cells)
    cutter.add(features(cells))
    cutter.result
  }

  /** of the cell from 0, 0 to 500, 500 */
  def plan: RegionCell = plans(CellRange(0, 0, 0, 0, RegionCell.side))(WorldCell(0, 0, RegionCell.side))

  private def next(): Long = {
    lastId += 1
    lastId
  }
}


object MapSketch {
  /** level at 0, the water 10 m below */
  val ground: RegionHeights = RegionHeights.level(0, waterLevel = -10)
}
