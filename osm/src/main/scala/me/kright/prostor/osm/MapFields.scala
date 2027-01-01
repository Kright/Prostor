package me.kright.prostor.osm

import me.kright.prostor.region.*


/** What a plan tells by fields of their own out of the tags of the map: beside the planners and the `of` of the kinds nobody reads them. Null is for what the map does not tell. */
private[osm] object MapFields {
  private val forts = Vector("fort", "city_gate", "citywalls", "tower", "gate", "ruins", "castle_wall")
  private val strongholds = Vector("defensive", "fortress", "castrum", "kremlin", "hillfort")
  private val windowless = Vector("chimney", "communications_tower", "communication", "mast", "cooling_tower", "cooling", "silo", "storage_tank", "water_tower", "gasometer", "radar", "lighting")

  /** @param area m² of its outline */
  def role(tags: Map[String, String], kind: BuildingKind, area: Double): BuildingRole | Null = {
    def isAny(values: Vector[String], keys: String*): Boolean = keys.exists(tags.get(_).exists(values.contains))
    def is(key: String, values: String*): Boolean = tags.get(key).exists(values.contains)

    if (kind == BuildingKind.Monument) {
      if (isAny(Vector("obelisk"), "man_made", "building", "memorial")) BuildingRole.Obelisk
      else if (isAny(Vector("column"), "man_made", "building", "memorial", "historic")) BuildingRole.Column
      else null
    }
    else if (is("barrier", "city_wall") || is("historic", "city_wall") || is("wall", "castle_wall")) BuildingRole.Fort
    else if (isAny(forts, "historic", "building") || isAny(strongholds, "castle_type") || is("man_made", "tower") && tags.contains("historic")) BuildingRole.Fort
    else if (kind == BuildingKind.Civic && is("man_made", "tower") && area < 400) BuildingRole.Tower
    else if (kind == BuildingKind.Tower) if (isAny(windowless, "man_made", "tower:type")) BuildingRole.Windowless else null
    else if (kind == BuildingKind.Church) null
    else if (tags.contains("castle_type") || is("historic", "castle", "manor", "palace") || is("building", "castle", "palace")) BuildingRole.Palace
    else if (kind == BuildingKind.Shed && tags.get("building").exists(_.startsWith("garage"))) BuildingRole.Garages
    else null
  }

  /** who counts the lanes sees them */
  def laneMarks(tags: Map[String, String]): Boolean | Null = tags.get("lane_markings") match {
    case Some("yes") => true
    case Some("no") => false
    case _ => if (tags.contains("lanes")) true else null
  }

  def wallMaterial(tags: Map[String, String]): WallMaterial | Null = {
    val told = Vector("building:material", "building:facade:material", "facade:material").flatMap(tags.get)
    told.headOption.getOrElse("") match {
      case "brick" | "bricks" => WallMaterial.Brick
      case "stone" | "limestone" | "sandstone" => WallMaterial.Stone
      case "timber_framing" => WallMaterial.Timbered
      case "panel" | "concrete_panels" => WallMaterial.Panels
      case "glass" | "mirror" => WallMaterial.Glass
      case "metal" | "metal_plates" | "steel" => WallMaterial.Metal
      case _ => if (told.contains("stainless_steel")) WallMaterial.StainlessSteel else null
    }
  }

  def yearBuilt(tags: Map[String, String]): Int = first(tags, "start_date", "building:year").take(4).toIntOption.getOrElse(0)

  def access(tags: Map[String, String]): StreetAccess = {
    def isClosed(key: String): Boolean = tags.get(key).exists(word => word == "no" || word == "private")

    if (isClosed("access")) StreetAccess.Nobody else if (isClosed("motor_vehicle") || isClosed("vehicle")) StreetAccess.FeetAlone else StreetAccess.Everybody
  }

  /** m/s of `50`, `30 mph`; 0 for none */
  def speedLimit(tags: Map[String, String]): Double = {
    val told = tags.getOrElse("maxspeed", "")
    told.takeWhile(_.isDigit).toDoubleOption.fold(0.0)(number => if (told.contains("mph")) number * 0.447 else number / 3.6)
  }

  def isBridge(tags: Map[String, String]): Boolean = tags.get("bridge").exists(_ != "no")

  /** any number, `1.5` too */
  def layer(tags: Map[String, String]): Option[Double] = tags.get("layer").flatMap(_.toDoubleOption)

  /** @param side `left` or `right` */
  def parking(tags: Map[String, String], side: String): StreetParking | Null = first(tags, s"parking:$side", "parking:both", s"parking:lane:$side", "parking:lane:both") match {
    case "" => null
    case "lane" | "parallel" | "street_side" | "half_on_kerb" => StreetParking.Along
    case "diagonal" | "perpendicular" => StreetParking.Across
    case _ => StreetParking.Nowhere
  }

  def crossing(tags: Map[String, String]): CrossingPaint | Null = {
    val crossing = tags.getOrElse("crossing", "")
    if (crossing == "unmarked" || crossing == "no") CrossingPaint.Unmarked
    else tags.getOrElse("crossing:markings", "") match {
      case "no" => CrossingPaint.Unmarked
      case "lines" => CrossingPaint.Lines
      case "dots" | "dashes" => CrossingPaint.Dots
      case "surface" => CrossingPaint.Surface
      case "" => if (crossing == "zebra" || crossing == "marked" || crossing == "uncontrolled" || crossing == "traffic_signals") CrossingPaint.Zebra else null
      case _ => CrossingPaint.Zebra
    }
  }

  def bridge(tags: Map[String, String]): BridgeStructure | Null = {
    val (structure, material) = (tags.getOrElse("bridge:structure", ""), tags.getOrElse("material", ""))
    if (material == "stone") BridgeStructure.StoneArches
    else if (structure == "arch" || structure == "humpback") if (material == "steel" || material == "metal") BridgeStructure.Arches else BridgeStructure.StoneArches
    else if (structure == "") null
    else BridgeStructure.Beams
  }

  /** by the first of the keys that is there */
  def direction(tags: Map[String, String], keys: String*): LineDirection | Null = first(tags, keys*) match {
    case "forward" => LineDirection.Forward
    case "backward" => LineDirection.Backward
    case "both" => LineDirection.Both
    case _ => null
  }

  def rowMaterial(tags: Map[String, String], kind: RowKind): RowMaterial | Null = kind match {
    case RowKind.Fence => first(tags, "fence_type", "material") match {
      case "" => null
      case "concrete" => RowMaterial.Concrete
      case "wood" | "panel" | "board" => RowMaterial.Boards
      case "split_rail" | "pole" => RowMaterial.Rails
      case _ => RowMaterial.Metal
    }
    case RowKind.Wall => first(tags, "material", "wall") match {
      case "brick" => RowMaterial.Brick
      case "concrete" | "noise_barrier" => RowMaterial.Concrete
      case "stone" | "dry_stone" | "gabion" => RowMaterial.Stone
      case _ => null
    }
    case _ => null
  }

  def species(tags: Map[String, String]): String = first(tags, "genus", "species", "taxon")

  def leaves(tags: Map[String, String]): LeafKind | Null = tags.getOrElse("leaf_type", "") match {
    case "broadleaved" => LeafKind.Broad
    case "needleleaved" => LeafKind.Needles
    case _ => null
  }

  /** metres; 0 for none that a tree may have */
  def treeHeight(tags: Map[String, String]): Double = tags.getOrElse("height", "").takeWhile(c => c.isDigit || c == '.').toDoubleOption.filter(height => height > 1 && height < 45).getOrElse(0)

  def spot(id: OsmId, place: GroundPoint, kind: SpotKind, tags: Map[String, String]): RegionSpot =
    RegionSpot(id.code, place, kind, heading = tags.get("direction").flatMap(_.toDoubleOption).fold(Double.NaN)(Math.toRadians), direction(tags, "traffic_signals:direction", "direction"), crossing(tags),
      hasShelter = if (tags.contains("shelter")) tags("shelter") == "yes" else null, treeHeight(tags), species(tags), leaves(tags), tags)

  private def first(tags: Map[String, String], keys: String*): String = keys.iterator.flatMap(tags.get).nextOption().getOrElse("")
}
