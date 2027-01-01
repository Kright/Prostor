package me.kright.prostor.osm

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.*
import me.kright.prostor.region.site.Chance
import org.locationtech.jts.geom.Envelope
import org.locationtech.jts.operation.overlayng.OverlayNG

import scala.collection.immutable.ArraySeq

/** Houses of a cell from the areas in it and near it: which part is of which house, and what the map does not tell of them. */
private[osm] final class BuildingPlanner(square: WorldCell, areas: ArraySeq[MapArea], custom: RoofCustom, usualWalls: UsualWalls) {
  private val wholes = areas.filter(area => area.isBuilding && !area.isPart).sortBy(area => (area.id.kind.ordinal, area.id.number, area.shape.middle.x, area.shape.middle.z))
  private val places = new PlaceIndex(wholes.indices)(i => Jts.box(wholes(i).shape.outline))

  private val partsOf: Map[Int, ArraySeq[MapArea]] = areas.filter(_.isPart).sortBy(_.id.number).groupBy(houseOf)

  /** those where the map tells the height, by which the others go */
  private val told: ArraySeq[ToldHouse] = for (house <- wholes; case one: ToldHouse <- ArraySeq(ToldHouse.of(house))) yield one

  val buildings: ArraySeq[Building] = {
    val ofWholes = for (i <- wholes.indices; house = wholes(i) if isHere(house.shape); one <- withParts(house, partsOf.getOrElse(i, ArraySeq.empty[MapArea]))) yield one
    val alone = for (part <- partsOf.getOrElse(-1, ArraySeq.empty[MapArea]) if isHere(part.shape)) yield building(part, part.id, part.shape, part.shape.middle, part.tags, Double.NaN, part.wholeArea)
    val told = ArraySeq.from(ofWholes) ++ alone
    val shafts = new ShaftFinder(told)
    told ++ (for {
      i <- partsOf.keysIterator.toArray.sorted if i >= 0 && isHere(wholes(i).shape)
      house = wholes(i)
      (shape, bottom, top) <- shafts.of(house)
    } yield {
      val body = building(house, house.id, shape, house.shape.middle, BuildingPlanner.tagsForParts(house.tags), top, house.wholeArea)
      body.copy(height = top, minHeight = bottom, levels = if (body.kind == BuildingKind.Monument) 0 else Math.max(1, Math.round((top - bottom) / body.kind.levelHeight).toInt), roof = RoofShape.Flat, roofHeight = 0)
    })
  }

  private def isHere(house: GroundShape): Boolean = square.contains(house.middle.x, house.middle.z)

  /** the smallest that has a point of it, -1 for none */
  private def houseOf(part: MapArea): Int = {
    val inside = part.shape.toJts.getInteriorPoint.nn
    val around = places.near(new Envelope(inside.getCoordinate)).filter(i => wholes(i).shape.contains(inside.getX, inside.getY))
    around.minByOption(i => wholes(i).shape.area).getOrElse(-1)
  }

  private def withParts(house: MapArea, parts: ArraySeq[MapArea]): ArraySeq[Building] = {
    val foot = house.shape.middle
    if (parts.isEmpty) return ArraySeq(building(house, house.id, house.shape, foot, house.tags, Double.NaN, house.wholeArea))
    val kept = BuildingPlanner.tagsForParts(house.tags)
    val ofParts = parts.map(part => building(part, house.id, part.shape, foot, kept ++ part.tags, UsualWalls.told(house.tags, kindOf(house)), house.wholeArea))
    if (kindOf(house) == BuildingKind.Monument) return ofParts
    // the map should cover all of a house with parts, and often has a tower alone
    val covered = Jts.union(parts.map(_.shape.toJts))
    val rest = Jts.overlay(house.shape.toJts, covered, OverlayNG.DIFFERENCE)
    if (rest.getArea < house.wholeArea * 0.15) return ofParts
    val isTowerTold = !house.tags.contains("building:levels") && ofParts.exists(_.height > TagNumbers.metres(house.tags, "height") - 1.5)
    val body = if (isTowerTold) house.tags - "height" else if (house.tags.contains("building:levels")) house.tags - "height" else house.tags
    val ofRest = GroundShape.of(rest).filter(shape => !shape.toJts.buffer(-0.5).nn.isEmpty).map(building(house, house.id, _, foot, body, Double.NaN, house.wholeArea))
    ofParts ++ ofRest
  }

  /** @param wallsOfWhole metres to the eaves if its tags tell none; NaN to go by the neighbours */
  private def building(area: MapArea, whole: OsmId, shape: GroundShape, foot: GroundPoint, tags: Map[String, String], wallsOfWhole: Double, areaOfWhole: Double): Building = {
    val kind = MapKinds.building(tags, shape.area, areaOfWhole)
    val fall = fallOf(shape, tags)
    val levels = TagNumbers.metres(tags, "building:levels")
    val told = TagNumbers.metres(tags, "height", "building:height", "est_height")
    val height = if (levels > 0 && told > levels * BuildingPlanner.mostOfLevel) Double.NaN else told
    val minLevel = TagNumbers.metres(tags, "building:min_level", "min_level")
    val usualWalls = if (levels > 0 || !height.isNaN) Double.NaN else if (!wallsOfWhole.isNaN) wallsOfWhole else wallsNear(shape.middle, shape.area, kind, Chance.of(area.id.code))
    val roofLevels = TagNumbers.metres(tags, "roof:levels")
    val house = Building.of(shape, height, levels, kind, MapKinds.roofShape(tags),
      roofHeight = ArraySeq(TagNumbers.metres(tags, "roof:height"), Math.tan(Math.toRadians(TagNumbers.metres(tags, "roof:angle"))) * Building.across(shape, fall) / 2, if (roofLevels > 0) roofLevels * 2.8 else Double.NaN).find(_ > 0).getOrElse(Double.NaN),
      fall,
      minHeight = ArraySeq(TagNumbers.metres(tags, "min_height", "building:min_height"), minLevel * kind.levelHeight).find(!_.isNaN).getOrElse(Double.NaN),
      foot, area.id.code, custom, usualWalls, usualRoof = walls => custom.roof(kind, shape.area, walls, area.shape, isBesideOther(area), flatHere))
    val material = MapKinds.roofMaterial(tags)
    house.copy(whole = whole.code, levels = if (levels > 0 && house.levels > 0) Math.max(1, Math.round(levels - (if (minLevel > 0) minLevel else 0)).toInt) else house.levels,
      colour = TagNumbers.colour(tags, "building:colour", "building:color", "building:facade:colour"), roofColour = TagNumbers.colour(tags, "roof:colour", "roof:color"),
      roofMaterial = if (material != null) material else house.roofMaterial, material = MapFields.wallMaterial(tags), role = MapFields.role(tags, kind, shape.area), yearBuilt = MapFields.yearBuilt(tags),
      name = tags.getOrElse("name", ""), isRoofGuessed = !tags.contains("roof:shape"), isFallGuessed = !tags.contains("roof:direction") && !tags.contains("roof:orientation"),
      isRoofMaterialGuessed = !tags.contains("roof:material"), tags = tags)
  }

  /** The weighted median of twelve houses that are near and alike in kind and size, and of what is usual here; a twentieth more or less, or roofs would lie in one plane. */
  private def wallsNear(place: GroundPoint, area: Double, kind: BuildingKind, chance: Double): Double = {
    val near = for (house <- told if house.kind == kind || !isOfItsOwn(kind) && !isOfItsOwn(house.kind); away = (house.at - place).length / 60 if away < 5) yield {
      val size = 2.5 * Math.log(house.area / area)
      (away * away + size * size + (if (house.kind == kind) 0 else 4), house.walls)
    }
    val usual = (usualWalls.weight, usualWalls(kind, area, custom))
    val weighed = (near.sortBy(_(0)).take(12).map((unlike, walls) => (1 / (1 + unlike), walls)) :+ usual).sortBy(_(1))
    val sums = weighed.scanLeft(0.0)(_ + _(0)).tail
    weighed(sums.indexWhere(_ >= sums.last / 2))(1) * (0.95 + 0.1 * chance)
  }

  private def kindOf(house: MapArea): BuildingKind = MapKinds.building(house.tags, house.shape.area, house.wholeArea)

  /** says nothing of the height of other kinds, nor they of its own */
  private def isOfItsOwn(kind: BuildingKind): Boolean = kind match {
    case BuildingKind.Shed | BuildingKind.Church | BuildingKind.Tower | BuildingKind.Greenhouse | BuildingKind.Canopy | BuildingKind.Monument => true
    case _ => false
  }

  /** a shed in the yard does not make a row */
  private def isBesideOther(house: MapArea): Boolean = {
    val shape = house.shape.toJts
    val around = Jts.box(house.shape.outline)
    around.expandBy(BuildingPlanner.gap)
    places.near(around).iterator.map(wholes(_)).exists(other => other.id != house.id && other.shape.area > 45 && !isOfItsOwn(kindOf(other)) && other.shape.toJts.isWithinDistance(shape, BuildingPlanner.gap))
  }

  /** the share of flat ones among the roofs that the map tells here, those of sheds and towers aside; NaN where it tells few */
  private lazy val flatHere: Double = {
    val roofs = for (area <- areas if area.shape.area > 45 && (area.isBuilding || area.isPart); case roof: RoofShape <- ArraySeq(MapKinds.roofShape(area.tags))) yield roof
    if (roofs.length > 8) roofs.count(_ == RoofShape.Flat).toDouble / roofs.length else Double.NaN
  }

  /** where its roof falls to */
  private def fallOf(shape: GroundShape, tags: Map[String, String]): GroundPoint = {
    val told = compass(tags.getOrElse("roof:direction", tags.getOrElse("direction", "")))
    if (!told.isNaN) GroundPoint.ofCompass(told) else Building.usualFall(shape, isAlong = tags.get("roof:orientation").contains("across"))
  }

  /** radians from the north by the east; NaN for no direction */
  private def compass(value: String): Double = {
    val point = BuildingPlanner.compass.indexOf(value.toUpperCase)
    if (point >= 0) point * Math.PI / 8 else Math.toRadians(value.toDoubleOption.getOrElse(Double.NaN))
  }
}


private object BuildingPlanner {
  /** metres of height for each level told: more is a height in centimetres, as four houses of Cyprus of 3 levels have "900" */
  private val mostOfLevel = 200.0

  /** metres between houses of one row, for outlines are drawn by hand */
  private val gap = 0.8

  /** what a part has of its house: not how high that is */
  private def tagsForParts(tags: Map[String, String]): Map[String, String] =
    tags.filter((key, _) => key != "height" && key != "building:levels" && key != "min_height" && key != "building:min_level" && !key.startsWith("roof:") || key == "roof:colour" || key == "roof:material")

  private val compass = Vector("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
}
