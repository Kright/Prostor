package me.kright.prostor.region.surface

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.region.*
import me.kright.prostor.region.ground.Outlines
import me.kright.prostor.region.site.AlongLine
import org.locationtech.jts.geom.LineString
import org.locationtech.jts.geom.prep.{PreparedGeometry, PreparedGeometryFactory}
import org.locationtech.jts.linearref.LengthIndexedLine

import scala.collection.immutable.ArraySeq

/** A street or a path that may go through walls.
 *
 * @param goesOnBefore whether another begins where it does, and `goesOnAfter` where it ends: else a wall there closes it, or is the front of a tunnel */
private final class CrossingWay(cell: RegionCell, val street: Street, goesOnBefore: Boolean, goesOnAfter: Boolean) {
  import CrossingWay.*

  private val gap: Double = if (!street.kind.isForCars) 0.4 else if (GroundPlan.isRoad(street) && street.sidewalk != StreetSides.None) GroundPlan.pavementWidth(street) else 0.6
  /** metres from its middle to where a wall may stand that it crosses */
  val halfWidth: Double = street.width / 2 + gap
  /** without what lies before a wall that closes it; null if nothing is left */
  private val line: LineString | Null = {
    val whole = street.line.toJts
    val short = halfWidth + 0.3
    val (from, to) = (if (goesOnBefore) 0.0 else short, whole.getLength - (if (goesOnAfter) 0.0 else short))
    if (goesOnBefore && goesOnAfter) whole else if (to - from < 0.1) null else new LengthIndexedLine(whole).extractLine(from, to) match {
      case part: LineString if part.getNumPoints > 1 => part
      case _ => null
    }
  }
  private val middle: GroundLine | Null = if (line == null) null else new GroundLine(Jts.points(line))
  private val box = street.line.toJts.getEnvelopeInternal.nn.copy.nn
  box.expandBy(halfWidth)
  private lazy val wide: ArraySeq[PreparedGeometry] = band(halfWidth)
  private lazy val lanes: ArraySeq[PreparedGeometry] = band(street.width / 2 - 0.3)
  /** empty where it lies on the ground */
  private lazy val deck: FlatArray[DeckPoint] =
    if (!cell.decks.carries(street) || cell.decks.spanOf(street.nodes(0), street.nodes(1)) == null) FlatArray[DeckPoint](0) else cell.decks.line(street.line, street.nodes)

  def isNear(other: GroundLine): Boolean = line != null && box.intersects(other.toJts.getEnvelopeInternal)

  def isNear(from: GroundPoint, to: GroundPoint): Boolean = line != null && box.intersects(Jts.coordinate(from), Jts.coordinate(to))

  /** no bridge above a wall so high that stands there */
  def isInWayOf(at: GroundPoint, height: Double): Boolean = deck.size == 0 || {
    var nearest = 0
    for (i <- FastRange(deck.size)) if ((deck(i).place - at).length < (deck(nearest).place - at).length) nearest = i
    deck(nearest).y < cell.heights.land(at.x, at.z) + height
  }

  /** metres from `from` where it crosses such a piece of a wall */
  def crossings(from: GroundPoint, to: GroundPoint): ArraySeq[Double] = if (middle == null) ArraySeq.empty else {
    val found = ArraySeq.newBuilder[Double]
    val length = (to - from).length
    val along = (to - from) * (1 / length)
    for (i <- FastRange(middle.points.size - 1)) {
      val (a, way) = (middle.points(i), middle.points(i + 1) - middle.points(i))
      val across = along.x * way.z - along.z * way.x
      // a wall and a street that have a node in common meet there, to a rounding
      if (Math.abs(across) > 1e-9) {
        val off = a - from
        val (at, share) = ((off.x * way.z - off.z * way.x) / across, (off.x * along.z - off.z * along.x) / across)
        val touch = near / way.length
        if (at > -near && at < length + near && share > -touch && share < 1 + touch) found += Math.clamp(at, 0.0, length)
      }
    }
    found.result()
  }

  /** what of such a piece is in its way, metres from `from`
   *
   * @param isWide with what is left open beside it, else in its lanes alone */
  def within(from: GroundPoint, to: GroundPoint, isWide: Boolean): ArraySeq[Opening] = {
    val piece = Jts.factory.createLineString(Array(Jts.coordinate(from), Jts.coordinate(to))).nn
    val along = (to - from) * (1 / (to - from).length)
    def metres(x: Double, z: Double): Double = (x - from.x) * along.x + (z - from.z) * along.z
    for (band <- if (isWide) wide else lanes if band.intersects(piece); parts = Outlines.tried(piece, band.getGeometry.nn); i <- ArraySeq.range(0, parts.getNumGeometries); part = parts.getGeometryN(i).nn if part.getLength > 0.01) yield {
      val ends = part.getCoordinates.nn
      val (a, b) = (metres(ends.head.nn.x, ends.head.nn.y), metres(ends.last.nn.x, ends.last.nn.y))
      Opening(Math.min(a, b), Math.max(a, b))
    }
  }

  /** A place of a wall that goes along it, moved out of the carriageway.
   *
   * @param along the unit way of the wall
   * @param half  of its thickness */
  def atEdge(at: GroundPoint, along: GroundPoint, half: Double, height: Double): GroundPoint = {
    if (!box.contains(Jts.coordinate(at))) return at
    val near = AlongLine.nearest(street.line, at)
    val off = at - near.at
    val isAlong = Math.abs(near.way.x * along.z - near.way.z * along.x) < 0.5
    val isBeside = Math.abs(off.x * near.way.x + off.z * near.way.z) < 0.5 * near.metres
    val least = street.width / 2 + half
    if (near.metres < least && isAlong && isBeside && isInWayOf(at, height)) near.at + off * (least / near.metres) else at
  }

  private def band(half: Double): ArraySeq[PreparedGeometry] =
    if (middle == null) ArraySeq.empty else new Outlines(roundness = 2).bands(ArraySeq((middle, 2 * half)), more = 0).map(PreparedGeometryFactory.prepare(_).nn)
}


private object CrossingWay {
  /** metres */
  private inline val near = 0.02
}
