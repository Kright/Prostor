package me.kright.prostor.osm.land

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.source.*
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*
import org.locationtech.jts.geom.{Geometry, LineString, Polygon}
import org.locationtech.jts.operation.buffer.{BufferOp, BufferParameters}
import org.locationtech.jts.operation.linemerge.LineMerger
import org.locationtech.jts.operation.overlayng.{OverlayNG, OverlayNGRobust}
import org.locationtech.jts.simplify.DouglasPeuckerSimplifier

import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** Joins what is of one kind, closes the gaps between its pieces, and leaves out what is small.
 *
 * @param cells of the place, where nothing is */
private[osm] final class LandMaker(piece: MapPiece, cells: CellRange) {
  private val hole = GroundShape.rectangle(cells.west, cells.north, cells.east, cells.south).toJts
  private val box = GroundShape.rectangle(cells.west - OverviewMaker.reach, cells.north - OverviewMaker.reach, cells.east + OverviewMaker.reach, cells.south + OverviewMaker.reach)
  private val (features, coasts) = {
    val maker = new FeatureMaker(piece.place, piece.way)
    piece.relations.foreach(maker.add)
    piece.ways.foreach(maker.add)
    (maker.result, maker.coasts)
  }

  val waters: ArraySeq[OverviewWater] = {
    val all = for (area <- features.areas ++ Coast.areas(coasts, box); case kind: WaterKind <- ArraySeq(MapKinds.water(area.tags)) if kind != WaterKind.Basin) yield (kind, area.shape)
    WaterKind.values.to(ArraySeq).flatMap(kind => joined(all.filter(_(0) == kind).map(_(1)), gap = 0, step = 8, least = 20_000).map(OverviewWater(_, kind)))
  }

  val areas: ArraySeq[OverviewArea] = {
    val all = for (area <- features.areas if MapKinds.water(area.tags) == null; case kind: AreaKind <- ArraySeq(MapKinds.area(area.tags)); case far: AreaKind <- ArraySeq(LandMaker.fromAfar(kind))) yield (far, area.shape)
    LandMaker.order.flatMap(kind => joined(all.filter(_(0) == kind).map(_(1)), gap = 30, step = 25, least = 50_000).map(OverviewArea(_, kind)))
  }

  val roads: ArraySeq[OverviewRoad] = {
    val all = for (line <- features.lines if !line.tags.contains("tunnel") && !line.tags.getOrElse("highway", "").endsWith("_link"); case kind: StreetKind <- ArraySeq(MapKinds.street(line.tags))) yield (kind, line)
    for (kind <- all.map(_(0)).distinct.sortBy(_.ordinal); line <- merged(all.filter(_(0) == kind).map(_(1)), least = 300)) yield OverviewRoad(line, kind, kind.usualWidth)
  }

  val rivers: ArraySeq[OverviewRiver] = {
    // the line in the middle of a river that is an area as well lies in it
    val wide = waters.map(_.shape)
    for (line <- merged(features.lines.filter(line => MapKinds.waterway(line.tags) != null), least = 500); middle = line.points(line.points.size / 2) if !wide.exists(_.contains(middle.x, middle.z)))
      yield OverviewRiver(line, WaterKind.River.usualWidth)
  }

  /** @param gap   between pieces that is closed, metres
   * @param step  how far a border may be off
   * @param least m² of what is kept beside the place, five times as much at the end of the land; of holes too */
  private def joined(shapes: ArraySeq[GroundShape], gap: Double, step: Double, least: Double): ArraySeq[GroundShape] =
    if (shapes.isEmpty) ArraySeq.empty else {
      val all = Jts.union(shapes.map(_.toJts))
      val closed = if (gap == 0) all else buffered(buffered(all, gap), -gap)
      val simple = OverlayNGRobust.overlay(DouglasPeuckerSimplifier.simplify(closed, step), box.toJts, OverlayNG.INTERSECTION).nn
      GroundShape.of(OverlayNGRobust.overlay(simple, hole, OverlayNG.DIFFERENCE).nn).filter(shape => shape.area > least * (1 + 4 * beyond(shape.middle) / OverviewMaker.reach))
        .map(shape => new GroundShape(shape.outline, shape.holes.filter(hole => -GroundShape.signedArea(hole) > least)))
    }

  /** metres from the place */
  private def beyond(at: GroundPoint): Double =
    Math.max(0, Math.max(Math.max(cells.west - at.x, at.x - cells.east), Math.max(cells.north - at.z, at.z - cells.south)))

  private def buffered(geometry: Geometry, by: Double): Geometry =
    BufferOp.bufferOp(geometry, by, new BufferParameters(1, BufferParameters.CAP_FLAT, BufferParameters.JOIN_MITRE, 2)).nn

  private def merged(lines: ArraySeq[MapLine], least: Double): ArraySeq[GroundLine] =
    if (lines.isEmpty) ArraySeq.empty else {
      val merger = new LineMerger()
      lines.foreach(line => merger.add(line.line.toJts))
      val all = ArraySeq.from(merger.getMergedLineStrings.nn.asScala.iterator.collect { case line: LineString => DouglasPeuckerSimplifier.simplify(line, 10).nn })
      for (line <- all; within = Jts.overlay(line, box.toJts, OverlayNG.INTERSECTION); outside = Jts.overlay(within, hole, OverlayNG.DIFFERENCE); i <- ArraySeq.from(0 until outside.getNumGeometries);
           case piece: LineString <- ArraySeq(outside.getGeometryN(i)) if piece.getLength > least) yield new GroundLine(Jts.points(piece))
    }
}


private object LandMaker {
  import AreaKind.*

  /** the later lies on the earlier */
  val order: ArraySeq[AreaKind] = ArraySeq(Farmland, Meadow, Scrub, Wetland, Residential, Industrial, Commercial, Wood, Park, Sand, Rock)

  /** null for what is not told of the land around */
  def fromAfar(kind: AreaKind): AreaKind | Null = kind match {
    case Railway | Construction => Industrial
    case Grass => Meadow
    case Cemetery | Garden => Park
    case _ => if (order.contains(kind)) kind else null
  }
}
