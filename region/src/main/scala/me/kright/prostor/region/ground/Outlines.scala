package me.kright.prostor.region.ground

import me.kright.prostor.region.*
import org.locationtech.jts.geom.{Geometry, GeometryFactory, LineString, Polygon}
import org.locationtech.jts.operation.buffer.{BufferOp, BufferParameters}
import org.locationtech.jts.operation.overlayng.{OverlayNG, OverlayNGRobust}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Works on polygons of real maps: what JTS cannot do is left as it was and counted, never thrown.
 *
 * @param roundness pieces of a quarter of a circle */
private[region] final class Outlines(roundness: Int) {
  /** steps that were left out */
  var failed = 0

  /** bands along lines, joined where they meet
   *
   * @param widths of all of a band, metres
   * @param more   metres on each side */
  def bands(lines: ArraySeq[(GroundLine, Double)], more: Double, isRound: Boolean = true): ArraySeq[Polygon] = {
    val alike = lines.groupBy((_, width) => Math.round(width * 20))
    val parts = for ((_, group) <- alike.toVector.sortBy(_(0))) yield {
      val lineStrings = Outlines.factory.createMultiLineString(group.map(_(0).toJts).toArray).nn
      widened(lineStrings, group(0)(1) / 2 + more, if (isRound) BufferParameters.CAP_ROUND else BufferParameters.CAP_FLAT)
    }
    union(ArraySeq.from(parts).flatMap(Outlines.polygons))
  }

  /** the band on one side of a line
   *
   * @param isRight as one goes along it */
  def side(line: GroundLine, width: Double, isRight: Boolean): ArraySeq[Polygon] = {
    val parameters = new BufferParameters(roundness, BufferParameters.CAP_FLAT)
    parameters.setSingleSided(true)
    // to the left of JTS, whose y goes the other way than our z
    tried(ArraySeq.empty[Polygon])(Outlines.polygons(BufferOp.bufferOp(line.toJts, if (isRight) width else -width, parameters).nn))
  }

  def union(polygons: ArraySeq[Polygon]): ArraySeq[Polygon] =
    if (polygons.length < 2) polygons else tried(polygons)(Outlines.polygons(OverlayNGRobust.union(Outlines.factory.createMultiPolygon(polygons.toArray)).nn))

  def difference(a: ArraySeq[Polygon], b: ArraySeq[Polygon]): ArraySeq[Polygon] =
    if (a.isEmpty || b.isEmpty) a else tried(a) {
      Outlines.polygons(OverlayNGRobust.overlay(Outlines.factory.createMultiPolygon(a.toArray), Outlines.factory.createMultiPolygon(b.toArray), OverlayNG.DIFFERENCE).nn)
    }

  /** Gaps narrower than twice the radius are filled and corners between two sides become round.
   *
   * @param shapes may lie over one another
   * @param widened metres that they are wider already
   * @param isRound else corners stay sharp, which takes a third of the time */
  def closed(shapes: ArraySeq[Polygon], radius: Double, widened: Double = 0, isRound: Boolean = true): ArraySeq[Polygon] =
    if (shapes.isEmpty) shapes else tried(shapes) {
      val all: Geometry = Outlines.factory.createMultiPolygon(shapes.toArray).nn
      val wide = if (radius > widened) this.widened(all, radius - widened, BufferParameters.CAP_ROUND, isRound) else all
      Outlines.polygons(this.widened(wide, -radius, BufferParameters.CAP_ROUND, isRound))
    }

  /** with sharp corners */
  def grown(polygon: Polygon, by: Double): Polygon =
    Outlines.polygons(widened(polygon, by, BufferParameters.CAP_FLAT, isRound = false)).headOption.getOrElse(polygon)

  private def widened(geometry: Geometry, by: Double, cap: Int, isRound: Boolean = true): Geometry =
    tried[Geometry](Outlines.factory.createPolygon().nn)(BufferOp.bufferOp(geometry, by, new BufferParameters(roundness, cap, if (isRound) BufferParameters.JOIN_ROUND else BufferParameters.JOIN_MITRE, 2.5)).nn)

  private def tried[T](otherwise: T)(make: => T): T = try make catch {
    case _: RuntimeException =>
      failed += 1
      otherwise
  }
}


private[region] object Outlines {
  /** as exact as numbers are: on a grid JTS does the same some times slower, and [[GroundPartition]] has a grid of its own */
  private val factory = new GeometryFactory()

  /** what of a line is in a polygon, nothing if JTS cannot tell */
  def tried(line: LineString, polygon: Geometry): Geometry = try OverlayNGRobust.overlay(line, polygon, OverlayNG.INTERSECTION).nn catch {
    case _: RuntimeException => Outlines.factory.createLineString().nn
  }

  /** how much of some polygons lies in another, 0 to 1 */
  def share(polygons: ArraySeq[Polygon], within: Polygon): Double = try {
    val whole = polygons.iterator.map(_.getArea).sum
    polygons.iterator.map(OverlayNGRobust.overlay(_, within, OverlayNG.INTERSECTION).nn.getArea).sum / Math.max(whole, 1e-9)
  } catch {
    case _: RuntimeException => 0
  }

  def polygons(geometry: Geometry): ArraySeq[Polygon] = {
    val found = ArraySeq.newBuilder[Polygon]
    for (i <- 0 until geometry.getNumGeometries) geometry.getGeometryN(i) match {
      case polygon: Polygon => if (!polygon.isEmpty) found += polygon
      case one if one.getNumGeometries > 1 => found ++= polygons(one)
      case _ =>
    }
    found.result()
  }

  def rings(polygon: Polygon): Iterator[LineString] =
    Iterator.single(polygon.getExteriorRing.nn) ++ Iterator.tabulate(polygon.getNumInteriorRing)(polygon.getInteriorRingN(_).nn)
}
