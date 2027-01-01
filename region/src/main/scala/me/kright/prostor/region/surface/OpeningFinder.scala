package me.kright.prostor.region.surface

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer, FlatView}
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.region.*
import org.locationtech.jts.geom.LineString
import org.locationtech.jts.simplify.DouglasPeuckerSimplifier

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Where streets go through the walls of a cell. The map draws a wall over a street whole, or ends it at the middle of the street. */
private final class OpeningFinder(cell: RegionCell) {
  import OpeningFinder.*

  private val ways: ArraySeq[CrossingWay] = {
    val open = cell.streets.filter(!_.isTunnel)
    val met = mutable.LongMap.empty[Int]
    for (street <- open; node <- street.nodes) met(node) = met.getOrElse(node, 0) + 1
    open.map(street => new CrossingWay(cell, street, goesOnBefore = met(street.nodes.head) > 1, goesOnAfter = met(street.nodes.last) > 1))
  }

  def standing(row: RegionRow): ArraySeq[StandingRow] = {
    val near = ways.filter(_.isNear(row.line))
    if (near.isEmpty) return ArraySeq(StandingRow(row))

    val line = atEdges(row, near.filter(_.street.kind.isForCars))
    val openings = joined(near.flatMap(openingsOf(_, line, row.height)), least = leastPiece)
    if (openings.isEmpty) return ArraySeq(StandingRow(if (line eq row.line) row else row.copy(line = line)))

    val length = line.length
    val pieces = ArraySeq.newBuilder[StandingRow]
    for (i <- FastRange(openings.length + 1)) {
      val (from, to) = (if (i == 0) 0.0 else openings(i - 1).to, if (i == openings.length) length else openings(i).from)
      val piece = if (to - from > 0.05) part(line, from, to) else null
      if (piece != null) pieces += StandingRow(row.copy(line = piece), isOpenAtStart = i > 0, isOpenAtEnd = i < openings.length)
    }
    pieces.result()
  }

  /** What lies along a street and in it is the wall beside it: its width is a guess more often than the place of the wall. */
  private def atEdges(row: RegionRow, near: ArraySeq[CrossingWay]): GroundLine = {
    val half = StandingRow.thickness(row.kind) / 2
    val points = row.line.points
    val places = ArrayBuffer(points(0))
    var isMoved = false
    for (i <- FastRange(points.size - 1)) {
      val (from, to) = (points(i), points(i + 1))
      val (length, along) = ((to - from).length, (to - from) * (1 / (to - from).length))
      val count = if (near.exists(_.isNear(from, to))) Math.max(1, Math.ceil(length / stepAlong).toInt) else 1
      def moved(at: GroundPoint): GroundPoint = {
        val place = near.foldLeft(at)((place, way) => way.atEdge(place, along, half, row.height))
        isMoved |= place != at
        place
      }
      // at a corner it is moved for both of its sides
      places(places.length - 1) = moved(places.last)
      for (k <- 1 to count) places += moved(if (k == count) to else from + along * (length * k / count))
    }
    if (!isMoved) return row.line
    DouglasPeuckerSimplifier.simplify(GroundLine.of(places.to(ArraySeq)*).toJts, 0.02) match {
      case line: LineString if line.getNumPoints > 1 => new GroundLine(Jts.points(line))
      case _ => row.line
    }
  }

  /** metres along the wall */
  private def openingsOf(way: CrossingWay, line: GroundLine, height: Double): ArraySeq[Opening] = {
    val crossings = alongIt(way, line)((from, to) => way.crossings(from, to).map(at => Opening(at, at))).filter(at => way.isInWayOf(line.at(at.from).place, height))
    // what ends in the lanes, and what is caught between two streets
    val inLanes = if (!way.street.kind.isForCars) ArraySeq.empty[Opening] else
      alongIt(way, line)(way.within(_, _, isWide = false)).filter(part => way.isInWayOf(line.at((part.from + part.to) / 2).place, height))
    if (crossings.isEmpty) return inLanes

    val reach = 2 * way.halfWidth
    val whole = joined(alongIt(way, line)(way.within(_, _, isWide = true)), least = 0.01)
    // one that crosses at a flat angle opens what one goes through, and not all of the way it lies on
    inLanes ++ (for (at <- crossings; part <- whole if at.from > part.from - 0.05 && at.from < part.to + 0.05) yield Opening(Math.max(part.from, at.from - reach), Math.min(part.to, at.from + reach)))
  }

  /** @param find of a piece between two points, in metres from the first */
  private def alongIt(way: CrossingWay, line: GroundLine)(find: (GroundPoint, GroundPoint) => ArraySeq[Opening]): ArraySeq[Opening] = {
    val found = ArraySeq.newBuilder[Opening]
    var passed = 0.0
    for (i <- FastRange(line.points.size - 1)) {
      val (from, to) = (line.points(i), line.points(i + 1))
      if (way.isNear(from, to)) for (part <- find(from, to)) found += Opening(passed + part.from, passed + part.to)
      passed += (to - from).length
    }
    found.result()
  }

  private def joined(openings: ArraySeq[Opening], least: Double): ArraySeq[Opening] = {
    val found = ArrayBuffer.empty[Opening]
    for (next <- openings.sortBy(_.from)) {
      if (found.isEmpty || next.from > found.last.to + least) found += next
      else found(found.length - 1) = Opening(found.last.from, Math.max(found.last.to, next.to))
    }
    found.to(ArraySeq)
  }

  private def part(line: GroundLine, from: Double, to: Double): GroundLine | Null = {
    val kept = FlatBuffer[GroundPoint]()
    kept += Jts.rounded(line.at(from).place)
    var passed = 0.0
    for (i <- 1 until line.points.size - 1) {
      passed += (line.points(i) - line.points(i - 1)).length
      if (passed > from + 0.01 && passed < to - 0.01) kept += line.points(i)
    }
    val last = Jts.rounded(line.at(to).place)
    if (last != kept(kept.size - 1)) kept += last
    if (kept.size < 2) null else new GroundLine(FlatArray.from(kept: FlatView[GroundPoint]))
  }
}


private object OpeningFinder {
  /** metres: what is shorter between two openings is not left standing */
  private inline val leastPiece = 2.5
  /** metres from a place that is moved to the edge of a street to the next */
  private inline val stepAlong = 3.0
}


/** metres from the beginning of a line */
private final case class Opening(from: Double, to: Double)
