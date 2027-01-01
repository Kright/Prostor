package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.{FastRange, MathUtil}
import me.kright.prostor.region.ground.{Outlines, PolygonIndex}
import org.locationtech.jts.geom.{Envelope, Polygon}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** What of a bridge is in a cell and in its margin: streets, paths and rails that one deck carries, side by side.
 *
 * @param outlines that of an [[AreaKind.Bridge]] around it, or as wide as the streets on it with their pavements */
final class BridgeDeck private[region](val cell: RegionCell, val streets: ArraySeq[Street], val rails: ArraySeq[Rail], val outlines: ArraySeq[Polygon]) {
  private val segments: Array[DeckSegment] = {
    val found = mutable.ArrayBuffer.empty[DeckSegment]
    def add(line: GroundLine, nodes: Array[Long], width: Double): Unit =
      for (i <- FastRange(nodes.length - 1)) {
        val span = cell.decks.spanOf(nodes(i), nodes(i + 1))
        if (span != null) {
          val points = cell.decks.line(new GroundLine(FlatArray(line.points(i), line.points(i + 1))), Array(nodes(i), nodes(i + 1)))
          for (k <- FastRange(points.size - 1)) found += new DeckSegment(points(k), points(k + 1), width, span)
        }
      }
    for (street <- streets) add(street.line, street.nodes, if (street.kind.isForCars) street.width + 100 else street.width)
    for (rail <- rails) add(rail.line, rail.nodes, 50)
    found.toArray
  }
  /** by which its piers and arches stand */
  private val main: Array[DeckSegment] = {
    val widest = if (segments.isEmpty) 0.0 else segments.iterator.map(segment => segment.width + 0.001 * segment.span.length).max
    segments.filter(segment => segment.width + 0.001 * segment.span.length > widest - 1e-6)
  }
  private val index = new PolygonIndex(outlines)
  val isForCars: Boolean = streets.exists(_.kind.isForCars) || rails.nonEmpty
  val isArched: Boolean = main.nonEmpty && main(0).span.isArched
  val isStone: Boolean = main.nonEmpty && main(0).span.isStone

  def isEmpty: Boolean = segments.isEmpty

  def contains(x: Double, z: Double): Boolean = index.contains(x, z)

  /** of its surface; at its ends that of the ground */
  def height(x: Double, z: Double): Double = {
    var (y, toGround, sum) = (0.0, 0.0, 0.0)
    var i = 0
    while (i < segments.length) {
      val segment = segments(i)
      val share = segment.nearest(x, z)
      val out = segment.squaredDistance(x, z, share)
      val weight = 1 / ((out + 0.04) * (out + 0.04))
      y += weight * MathUtil.interpolate(segment.a.y, segment.b.y, share)
      toGround += weight * MathUtil.interpolate(segment.a.toGround, segment.b.toGround, share)
      sum += weight
      i += 1
    }
    val isNearGround = toGround / sum < 10
    if (isNearGround) MathUtil.interpolate(cell.heights.land(x, z), y / sum, MathUtil.smoothStep(0, 10, toGround / sum)) else y / sum
  }

  /** of its lower side: arches from pier to pier, or a beam; in a pier it is in the ground */
  def soffit(x: Double, z: Double): Double = {
    val (segment, share) = nearestOf(main, x, z)
    val (span, along) = (segment.span, MathUtil.interpolate(segment.a.along, segment.b.along, share))
    val top = height(x, z)
    if (!span.isArched) return top - (if (isForCars) 1.0 else 0.45)
    val (ground, water) = (cell.heights.bed(x, z), cell.heights.water(x, z))
    val half = span.pierWidth / 2
    if (span.piers.exists(pier => Math.abs(along - pier) < half)) return Math.min(ground - 1, top - 1)
    val left = span.piers.iterator.filter(_ < along).map(_ + half).maxOption.getOrElse(0.0)
    val right = span.piers.iterator.filter(_ > along).map(_ - half).minOption.getOrElse(span.length)
    val crown = top - (if (span.length > 60) 1.1 else 0.7)
    val springing = Math.max(water + 0.8, ground + 0.5)
    val rise = Math.clamp(crown - springing, 0.2, Math.max(0.3, (right - left) / 2))
    val off = Math.clamp((2 * along - left - right) / (right - left), -1.0, 1.0)
    crown - rise * (1 - Math.sqrt(1 - off * off))
  }

  /** lines across the deck where its arches bend, near and in the box */
  private[region] def stations(box: Envelope): ArraySeq[FlatArray[GroundPoint]] = {
    if (!isArched) return ArraySeq.empty
    val lines = ArraySeq.newBuilder[FlatArray[GroundPoint]]
    for (segment <- main if box.intersects(segment.a.x, segment.a.z) || box.intersects(segment.b.x, segment.b.z)) {
      val (span, length) = (segment.span, (segment.b.place - segment.a.place).length)
      val half = span.pierWidth / 2
      val (from, to) = (Math.min(segment.a.along, segment.b.along), Math.max(segment.a.along, segment.b.along))
      val edges = span.piers.flatMap(pier => Vector(pier - half - 0.04, pier - half + 0.04, pier + half - 0.04, pier + half + 0.04, pier - half - 0.6, pier + half + 0.6))
      val even = Iterator.iterate(Math.ceil(from / 2) * 2)(_ + 2).takeWhile(_ < to).filter(at => !span.piers.exists(pier => Math.abs(at - pier) < half + 0.9))
      for (along <- edges.iterator.filter(at => at >= from && at < to) ++ even) {
        val share = (along - segment.a.along) / (segment.b.along - segment.a.along)
        val at = (segment.a * (1 - share) + segment.b * share).place
        val aside = (segment.b.place - segment.a.place).right * (30 / length)
        val across = Jts.factory.createLineString(Array(Jts.coordinate(at - aside), Jts.coordinate(at + aside))).nn
        for (outline <- outlines) {
          val within = Outlines.tried(across, outline)
          for (i <- 0 until within.getNumGeometries) within.getGeometryN(i) match {
            case line: org.locationtech.jts.geom.LineString if line.getNumPoints > 1 && line.distance(Jts.factory.createPoint(Jts.coordinate(at))) < 6 => lines += Jts.points(line)
            case _ =>
          }
        }
      }
    }
    lines.result()
  }

  /** Its main line in pieces of some length, for who draws it from afar. */
  def pieces(length: Double): ArraySeq[(from: DeckPoint, to: DeckPoint)] = {
    val found = ArraySeq.newBuilder[(from: DeckPoint, to: DeckPoint)]
    var i = 0
    while (i < main.length) {
      val from = main(i).a
      var to = main(i).b
      i += 1
      while (i < main.length && main(i).a == to && (to.place - from.place).length < length) {
        to = main(i).b
        i += 1
      }
      found += ((from, to))
    }
    found.result()
  }

  /** where a pier stands, and the way along the bridge there */
  def piers: ArraySeq[(at: GroundPoint, way: GroundPoint, width: Double)] =
    for (segment <- ArraySeq.from(main); pier <- ArraySeq.from(segment.span.piers); if pier >= Math.min(segment.a.along, segment.b.along) && pier < Math.max(segment.a.along, segment.b.along)) yield {
      val share = (pier - segment.a.along) / (segment.b.along - segment.a.along)
      val way = segment.b.place - segment.a.place
      ((segment.a * (1 - share) + segment.b * share).place, way * (1 / way.length), segment.span.pierWidth)
    }

  private def nearestOf(of: Array[DeckSegment], x: Double, z: Double): (DeckSegment, Double) = {
    var (best, least, bestShare) = (0, Double.PositiveInfinity, 0.0)
    for (i <- FastRange(of.length)) {
      val share = of(i).nearest(x, z)
      val out = of(i).squaredDistance(x, z, share)
      if (out < least) {
        best = i
        least = out
        bestShare = share
      }
    }
    (of(best), bestShare)
  }
}


object BridgeDeck {
  /** The bridges of a cell. What lies side by side on one bridge, by its nodes, by its outline or by its nearness, is one deck; what crosses it higher or lower is another. */
  def of(cell: RegionCell): ArraySeq[BridgeDeck] = {
    val streets = cell.streets.filter(street => cell.decks.carries(street) && !street.isTunnel && street.nodes.length > 1 && cell.decks.spanOf(street.nodes(0), street.nodes(1)) != null)
    val rails = cell.rails.filter(rail => rail.isBridge && cell.decks.spanOf(rail.nodes(0), rail.nodes(1)) != null)
    val count = streets.length + rails.length
    if (count == 0) return ArraySeq.empty
    val outlines = new Outlines(roundness = 3)
    // with pavements
    def widthOf(i: Int): Double = if (i >= streets.length) 4.6 else {
      val street = streets(i)
      street.width + 2 * (if (!street.kind.isForCars || street.sidewalk == StreetSides.None) 0.4 else GroundPlan.pavementWidth(street))
    }
    def lineOf(i: Int): GroundLine = if (i < streets.length) streets(i).line else rails(i - streets.length).line
    val bands = ArraySeq.tabulate(count)(i => outlines.bands(ArraySeq((lineOf(i), widthOf(i))), 0, isRound = false))
    def nodesOf(i: Int): Array[Long] = if (i < streets.length) streets(i).nodes else rails(i - streets.length).nodes
    def layerOf(i: Int): Int = if (i < streets.length) streets(i).layer else rails(i - streets.length).layer
    val storeys = ArraySeq.tabulate(count)(i => new DeckLine(cell.decks.line(lineOf(i), nodesOf(i)), widthOf(i)))
    val areas = cell.areas.filter(GroundPlan.isBridge)
    val shapes = areas.map(_.shape.toJts)
    // on an outline, if most of its band is there and none of the layer of the outline is
    val within = Array.tabulate(count)(i => shapes.indices.filter(k => bands(i).nonEmpty && shapes(k).getEnvelopeInternal.nn.intersects(bands(i)(0).getEnvelopeInternal) && Outlines.share(bands(i), shapes(k)) > 0.35))
    def isOfLayer(i: Int, area: Int): Boolean = areas(area).layer != 0 && areas(area).layer == layerOf(i)
    val areasOf = Array.tabulate(count)(i => within(i).filter(k => isOfLayer(i, k) || !within.indices.exists(other => within(other).contains(k) && isOfLayer(other, k))))

    val groups = Array.tabulate(count)(i => mutable.ArrayBuffer(i))
    // a deck has one height at each place: what goes over another of its streets is another deck, though a ramp joins the two
    def join(a: Int, b: Int): Unit = if (groups(a) ne groups(b)) {
      if (!groups(a).exists(i => groups(b).exists(k => storeys(i).isOverOrUnder(storeys(k))))) {
        groups(a) ++= groups(b)
        for (i <- groups(b).toArray) groups(i) = groups(a)
      }
    }
    // the same in all cells, whatever order they have their streets in
    val order = ArraySeq.tabulate(count)(identity).sortBy(i => if (i < streets.length) (0, streets(i).id) else (1, rails(i - streets.length).id))
    val pairs = for (n <- 0 until count; m <- 0 until n) yield (order(m), order(n))
    val nodes = Array.tabulate(count)(i => nodesOf(i).toSet)
    val (level, sloping) = pairs.filter((i, k) => nodes(i).exists(nodes(k).contains)).partition((i, k) => layerOf(i) == layerOf(k))
    level.foreach(join(_, _))
    for ((i, k) <- pairs if groups(i) ne groups(k)) {
      val isTogether = areasOf(i).exists(areasOf(k).contains) || layerOf(i) == layerOf(k) && bands(i).exists(a => bands(k).exists(b => a.isWithinDistance(b, 0.8)))
      if (isTogether) join(i, k)
    }
    sloping.foreach(join(_, _))
    for (group <- ArraySeq.from(groups).distinctBy(System.identityHashCode)) yield {
      val own = ArraySeq.from(group.sorted)
      val shape = outlines.closed(outlines.union(own.flatMap(bands) ++ own.flatMap(areasOf(_)).distinct.map(shapes)), 0.8)
      new BridgeDeck(cell, own.filter(_ < streets.length).map(streets), own.filter(_ >= streets.length).map(i => rails(i - streets.length)), shape)
    }
  }
}


/** the middle of a street or a rail on a bridge */
private final class DeckLine(points: FlatArray[DeckPoint], val width: Double) {
  private val segments = Array.tabulate(points.size - 1)(i => new DeckSegment(points(i), points(i + 1), width, DeckLine.noSpan))
  private val box = new Envelope()
  for (i <- FastRange(points.size)) box.expandToInclude(points(i).x, points(i).z)
  box.expandBy(width / 2 + 1)

  /** Does the other lie on the same place somewhere, higher or lower by more than a slope makes it? */
  def isOverOrUnder(other: DeckLine): Boolean = box.intersects(other.box) && segments.exists { segment =>
    val steps = Math.max(1, Math.ceil((segment.b.place - segment.a.place).length / 1.5).toInt)
    (0 to steps).exists { k =>
      val share = k.toDouble / steps
      val at = segment.a * (1 - share) + segment.b * share
      other.box.contains(at.x, at.z) && other.isOverOrUnder(at, reach = (width + other.width) / 2 + 1)
    }
  }

  private def isOverOrUnder(at: DeckPoint, reach: Double): Boolean = segments.exists { segment =>
    val share = segment.nearest(at.x, at.z)
    segment.squaredDistance(at.x, at.z, share) < reach * reach && Math.abs(MathUtil.interpolate(segment.a.y, segment.b.y, share) - at.y) > DeckLine.storey
  }
}


private object DeckLine {
  /** metres */
  private val storey = 1.8
  private val noSpan = BridgeSpan(length = 0, piers = Array.empty, pierWidth = 0, isArched = false, isStone = false)
}


private final class DeckSegment(val a: DeckPoint, val b: DeckPoint, val width: Double, val span: BridgeSpan) {
  private val (wayX, wayZ) = (b.x - a.x, b.z - a.z)
  private val inverse = 1 / Math.max(wayX * wayX + wayZ * wayZ, 1e-9)

  def nearest(x: Double, z: Double): Double = Math.clamp(((x - a.x) * wayX + (z - a.z) * wayZ) * inverse, 0.0, 1.0)

  def squaredDistance(x: Double, z: Double, share: Double): Double = {
    val (outX, outZ) = (x - a.x - wayX * share, z - a.z - wayZ * share)
    outX * outX + outZ * outZ
  }
}
