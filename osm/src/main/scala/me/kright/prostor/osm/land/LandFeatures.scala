package me.kright.prostor.osm.land

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** The land around as it is made, before its heights. On the disk it lies as a [[FeatureFile]], each kind by its name in the tags. */
private[osm] final case class LandFeatures(areas: ArraySeq[OverviewArea], waters: ArraySeq[OverviewWater], roads: ArraySeq[OverviewRoad], rivers: ArraySeq[OverviewRiver], homes: ArraySeq[LandHome])


private[osm] object LandFeatures {
  // they are joined of many things of the map
  private val noId = OsmId(OsmKind.Way, 0)

  def of(land: LandFeatures): MapFeatures = {
    def area(shape: GroundShape, tag: (String, String)): MapArea = MapArea(noId, shape, shape.area, Map(tag))

    def line(line: GroundLine, width: Double, tags: (String, String)*): MapLine = MapLine(noId, line, new Array[Long](line.points.size), tags.toMap + ("width" -> width.toString))

    new MapFeatures(
      spots = land.homes.map(home => MapSpot(noId, home.at, Map("houses" -> home.perHectare.toString, "height" -> home.height.toString, "bare" -> home.isBare.toString))),
      lines = land.roads.map(road => line(road.line, road.width, "road" -> road.kind.toString)) ++ land.rivers.map(river => line(river.line, river.width)),
      areas = land.areas.map(one => area(one.shape, "area" -> one.kind.toString)) ++ land.waters.map(one => area(one.shape, "water" -> one.kind.toString)))
  }

  def read(features: MapFeatures): LandFeatures = {
    val (areas, waters) = features.areas.partition(_.tags.contains("area"))
    val (roads, rivers) = features.lines.partition(_.tags.contains("road"))
    LandFeatures(
      areas.map(one => OverviewArea(one.shape, AreaKind.valueOf(one.tags("area")))),
      waters.map(one => OverviewWater(one.shape, WaterKind.valueOf(one.tags("water")))),
      roads.map(one => OverviewRoad(one.line, StreetKind.valueOf(one.tags("road")), one.tags("width").toDouble)),
      rivers.map(one => OverviewRiver(one.line, one.tags("width").toDouble)),
      features.spots.map(one => LandHome(one.place, one.tags("houses").toDouble, one.tags("height").toDouble, one.tags("bare").toBoolean)))
  }
}
