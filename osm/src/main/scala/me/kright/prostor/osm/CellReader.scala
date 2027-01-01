package me.kright.prostor.osm

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.*
import org.locationtech.jts.operation.overlayng.OverlayNG

import scala.collection.immutable.ArraySeq

/** Understands the map of a cell: what the map does not tell is guessed, always alike for the same map.
 *
 * @param walls   of houses of which the map does not tell
 * @param heights and the others as the cell is to have them
 * @param place   where on the Earth the cell is */
private[osm] final class CellReader(walls: UsualWalls, heights: RegionHeights, decks: BridgeDecks, place: GeoPoint) {
  import CellReader.*

  /** @param features of this cell with its margin, as [[RegionStore]] has them */
  def read(square: WorldCell, features: MapFeatures): RegionCell = {
    val streets = new StreetPlanner(features.lines)
    new RegionCell(square, heights, decks, new BuildingPlanner(square, features.areas, RoofCustom.at(place), walls).buildings, streets.streets, streets.rails, areas(features), watersOf(square, features), rows(square, features.lines),
      spots = for (spot <- features.spots if square.contains(spot.place.x, spot.place.z); case kind: SpotKind <- Some(MapKinds.spot(spot.tags))) yield MapFields.spot(spot.id, spot.place, kind, spot.tags),
      footprints = footprintsOf(features), place)
  }
}


private[osm] object CellReader {
  /** It goes up when the same map gives other cells or another land around: `RegionVersionSuite`. */
  val version = 4

  /** streets, rails and the outlines of bridges, for who reckons how high these are */
  def waysOf(square: WorldCell, features: MapFeatures, heights: RegionHeights): RegionCell = {
    val streets = new StreetPlanner(features.lines)
    new RegionCell(square, heights, streets = streets.streets, rails = streets.rails, areas = areas(features).filter(GroundPlan.isBridge))
  }

  /** what is seen of it from so far away that houses are roofs alone */
  def groundOf(square: WorldCell, features: MapFeatures, heights: RegionHeights): RegionCell = {
    val streets = new StreetPlanner(features.lines)
    new RegionCell(square, heights, streets = streets.streets, rails = streets.rails, areas = areas(features), waters = watersOf(square, features), footprints = footprintsOf(features))
  }

  private def footprintsOf(features: MapFeatures): ArraySeq[GroundShape] =
    for (area <- features.areas if area.isBuilding && MapKinds.building(area.tags, area.shape.area, area.wholeArea) != BuildingKind.Canopy) yield area.shape

  private def areas(features: MapFeatures): ArraySeq[RegionArea] =
    features.areas.sortBy(area => (-area.wholeArea, area.id.number)).flatMap { area =>
      val kind = if (area.isBuilding || area.isPart || MapKinds.water(area.tags) != null) null else MapKinds.area(area.tags)
      if (kind == null) None else Some(RegionArea(area.id.code, area.shape, kind, area.wholeArea, MapKinds.surface(area.tags), isBridge = MapFields.isBridge(area.tags),
        layer = MapFields.layer(area.tags).fold(0)(_.toInt), MapFields.bridge(area.tags), area.tags))
    }

  /** for who needs nothing else of a cell */
  def watersOf(square: WorldCell, features: MapFeatures): ArraySeq[RegionWater] = {
    val wide = for (area <- features.areas if !area.isBuilding && !area.isPart; case kind: WaterKind <- Some(MapKinds.water(area.tags))) yield RegionWater(area.id.code, area.shape, kind, MapKinds.isFountain(area.tags), area.tags)
    val narrow = for (line <- features.lines; case kind: WaterKind <- Some(MapKinds.waterway(line.tags))) yield {
      val told = TagNumbers.metres(line.tags, "width", "est_width")
      // the line along the middle of a river that is an area as well lies in it, and nothing is left of it
      val band = line.line.toJts.buffer(Math.clamp(if (told.isNaN) kind.usualWidth else told, 0.5, 60.0) / 2, 4)
      val within = Jts.overlay(band, GroundShape.of(square).toJts, OverlayNG.INTERSECTION)
      val dry = wide.foldLeft(within)((left, water) => if (left.isEmpty) left else Jts.overlay(left, water.shape.toJts, OverlayNG.DIFFERENCE))
      val isBesideWide = dry.getArea < within.getArea * 0.5
      if (isBesideWide) ArraySeq.empty[RegionWater] else GroundShape.of(dry).map(RegionWater(line.id.code, _, kind, isFountain = false, line.tags))
    }
    wide ++ narrow.flatten
  }

  private def rows(square: WorldCell, lines: ArraySeq[MapLine]): ArraySeq[RegionRow] =
    for {
      line <- lines
      case kind: RowKind <- ArraySeq(MapKinds.row(line.tags))
      told = TagNumbers.metres(line.tags, "height")
      piece <- line.line.within(square)
      // the wall around a fountain, told on its water, is a rim to sit on
      isRim = kind == RowKind.Wall && MapKinds.water(line.tags) != null
      isTold = told > 0.1 && told < 60
      isOnBridge = MapFields.layer(line.tags).exists(_ > 0)
    } yield RegionRow(line.id.code, piece, kind, if (isTold) told else if (isRim) 0.5 else kind.usualHeight, MapFields.rowMaterial(line.tags, kind), isRim, isOnBridge, isHeightGuessed = !isTold,
      MapFields.species(line.tags), MapFields.leaves(line.tags), line.tags)
}
