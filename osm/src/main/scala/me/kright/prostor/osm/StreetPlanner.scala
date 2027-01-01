package me.kright.prostor.osm

import me.kright.prostor.osm.MapFields.isBridge
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

private[osm] final class StreetPlanner(lines: ArraySeq[MapLine]) {
  private val pavements = new SidewalkLines(for (line <- lines if MapKinds.isSidewalk(line.tags)) yield line.line)

  val streets: ArraySeq[Street] = lines.flatMap { line =>
    val kind = MapKinds.street(line.tags)
    if (kind == null) None else Some(streetOf(line, kind))
  }

  val rails: ArraySeq[Rail] = lines.flatMap { line =>
    val kind = MapKinds.rail(line.tags)
    if (kind == null) None else {
      val tags = line.tags
      val gauge = tags.get("gauge").flatMap(_.takeWhile(_.isDigit).toDoubleOption).filter(gauge => gauge > 300 && gauge < 3000).getOrElse(1435.0) / 1000
      Some(Rail(line.id.code, line.line, StreetPlanner.idsOf(line.nodes), kind, gauge, isPaved = kind == RailKind.Tram && !tags.get("surface").exists(_ == "grass") && !tags.get("tram").contains("separate"), layerOf(tags), isBridge(tags), isTunnel(tags) || kind == RailKind.Subway && !tags.contains("bridge") && !tags.contains("tunnel") && layerOf(tags) < 0,
        isSiding = tags.getOrElse("service", "") != "", MapFields.direction(tags, "railway:preferred_direction"), MapFields.bridge(tags), tags))
    }
  }

  private def streetOf(line: MapLine, kind: StreetKind): Street = {
    val tags = line.tags
    val isOneWay = tags.get("oneway").exists(way => way == "yes" || way == "1" || way == "true") || kind == StreetKind.Motorway && !tags.get("oneway").contains("no") || tags.get("junction").contains("roundabout")
    val lanes = if (!kind.isForCars) 0 else tags.get("lanes").flatMap(_.takeWhile(_.isDigit).toIntOption).filter(count => count > 0 && count < 17).getOrElse(kind.usualLanes(isOneWay))
    val width = widthOf(kind, tags, lanes, isOneWay)
    Street(line.id.code, line.line, StreetPlanner.idsOf(line.nodes), kind, width, lanes, isOneWay, sidewalkOf(line, kind, width), told(MapKinds.surface(tags), kind.usualSurface), layerOf(tags), isBridge(tags), isTunnel(tags),
      isPassage = tags.get("tunnel").contains("building_passage") || tags.get("covered").exists(how => how == "yes" || how == "arcade"), MapFields.access(tags),
      lanesBackward = tags.get("lanes:backward").flatMap(_.toIntOption).getOrElse(0), MapFields.laneMarks(tags), isMotorroad = tags.get("motorroad").contains("yes"), MapFields.speedLimit(tags),
      MapFields.parking(tags, "left"), MapFields.parking(tags, "right"), MapFields.crossing(tags), MapFields.bridge(tags), isRoundabout = tags.get("junction").exists(how => how == "roundabout" || how == "circular"), name = tags.getOrElse("name", ""), tags)
  }

  private def told(surface: StreetSurface | Null, usual: StreetSurface): StreetSurface = if (surface == null) usual else surface

  private def widthOf(kind: StreetKind, tags: Map[String, String], lanes: Int, isOneWay: Boolean): Double = {
    val told = TagNumbers.metres(tags, "width", "width:carriageway", "est_width")
    if (told >= 0.4 && told <= 60) return told
    if (!kind.isForCars) return kind.usualWidth
    // cars that stand along the kerb have a lane of their own, which `lanes` does not count
    def standing(side: String): Double = {
      val how = MapFields.parking(tags, side)
      if (how == null) 0 else how.width
    }
    val ofLanes = if (tags.contains("lanes")) lanes * (if (kind == StreetKind.Motorway || kind == StreetKind.Trunk) 3.6 else if (kind == StreetKind.Service || kind == StreetKind.LivingStreet) 2.8 else 3.1) + (if (lanes == 1) 0.6 else 0.4)
    else kind.usualWidth(isOneWay)
    ofLanes + (standing("left") + standing("right"))
  }

  private def sidewalkOf(line: MapLine, kind: StreetKind, width: Double): StreetSides = {
    val tags = line.tags
    if (!kind.isForCars) return StreetSides.None
    def isTold(key: String): Option[Boolean] = tags.get(key).map(_ == "yes")
    val told = tags.getOrElse("sidewalk", tags.getOrElse("sidewalk:both", ""))
    told match {
      case "both" | "yes" => StreetSides.Both
      case "left" => StreetSides.Left
      case "right" => StreetSides.Right
      case "no" | "none" | "separate" => StreetSides.None
      case _ =>
        val (left, right) = (isTold("sidewalk:left"), isTold("sidewalk:right"))
        if (left.nonEmpty || right.nonEmpty) StreetSides.of(left.contains(true), right.contains(true))
        else if (isBridge(tags) || isTunnel(tags)) kind.usualSidewalk else pavements.sidesWithout(kind.usualSidewalk, line.line, width)
    }
  }

  private def layerOf(tags: Map[String, String]): Int = MapFields.layer(tags).fold(if (isBridge(tags)) 1 else if (isTunnel(tags)) -1 else 0)(_.toInt)

  private def isTunnel(tags: Map[String, String]): Boolean = tags.get("tunnel").exists(how => how != "no" && how != "building_passage") || tags.get("location").contains("underground")
}


private object StreetPlanner {
  /** a [[RegionSpot]] at a node has the same */
  def idsOf(nodes: Array[Long]): Array[Long] = nodes.map(OsmId(OsmKind.Node, _).code)
}
