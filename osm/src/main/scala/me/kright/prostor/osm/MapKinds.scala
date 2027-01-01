package me.kright.prostor.osm

import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*

/** What a thing of the map is, by its tags; null where they do not tell, or it is of no use to a region. */
private[osm] object MapKinds {
  /** @param area    m² of its outline: a map mostly says no more than that there is a house
   * @param ofWhole that of the house whose part it is */
  def building(tags: Map[String, String], area: Double, ofWhole: Double): BuildingKind = if (isMonument(tags, ofWhole)) BuildingKind.Monument else ofUse(tags, area)

  private def isMonument(tags: Map[String, String], ofWhole: Double): Boolean = {
    def has(key: String, values: Vector[String]): Boolean = tags.get(key).exists(values.contains)
    val isTold = has("building", statues) || has("man_made", statues)
    // a listed house, a tower and a bath of 1500 are monuments too, and a plaque hangs on a wall
    val isSmall = ofWhole < 150 && has("building", Vector("yes", "")) && !tags.contains("building:levels") && !has("man_made", towers) && !has("memorial", Vector("plaque", "blue_plaque", "mausoleum", "tomb"))
    isTold && ofWhole < 400 || isSmall && (has("historic", Vector("memorial", "monument", "column")) || tags.get("tourism").contains("artwork"))
  }

  private val statues = Vector("obelisk", "column", "statue", "monument", "memorial", "sculpture")

  private def ofUse(tags: Map[String, String], area: Double): BuildingKind = tags.getOrElse("building", tags.getOrElse("building:part", "")) match {
    case "house" | "detached" | "semidetached_house" | "terrace" | "bungalow" | "cabin" | "farm" | "villa" | "static_caravan" | "houseboat" => BuildingKind.House
    case "apartments" | "dormitory" => BuildingKind.Apartments
    case "residential" => if (area < 130) BuildingKind.House else BuildingKind.Apartments
    case "commercial" | "retail" | "office" | "hotel" | "supermarket" | "bank" | "kiosk" => BuildingKind.Commercial
    case "church" | "chapel" | "cathedral" | "mosque" | "synagogue" | "temple" | "monastery" | "basilica" | "shrine" | "religious" => BuildingKind.Church
    case "industrial" | "warehouse" | "hangar" | "factory" | "manufacture" | "storage_tank" | "silo" | "barn" | "stable" | "transportation" | "parking" => BuildingKind.Industrial
    case "garage" | "garages" | "shed" | "hut" | "service" | "carport" | "outbuilding" | "toilets" | "transformer_tower" => BuildingKind.Shed
    case "greenhouse" => BuildingKind.Greenhouse
    // a tower is a high house in one town and a part of the old wall in another
    case "tower" if area > 400 || tags.get("building:use").exists(use => use == "office" || use == "commercial") => BuildingKind.Commercial
    case "tower" | "water_tower" | "bell_tower" | "campanile" | "gate" | "city_gate" => BuildingKind.Tower
    case "roof" | "canopy" | "bridge" => BuildingKind.Canopy
    case "yes" | "no" | "" => ofOtherTags(tags, area)
    case _ => BuildingKind.Civic
  }

  /** has no less than a ground plan of its own; the wall of a town has one at times, and climbs a hill as no house does */
  def isBuilding(tags: Map[String, String]): Boolean =
    (tags.get("building").exists(kind => kind != "no" && kind != "construction") || towers.exists(tags.get("man_made").contains)) && !tags.get("barrier").exists(_.endsWith("wall")) && !isUnderground(tags)

  /** of a house that has another outline around it all */
  def isPart(tags: Map[String, String]): Boolean = tags.get("building:part").exists(_ != "no") && !isUnderground(tags)

  private val towers = Vector("tower", "water_tower", "silo", "storage_tank", "gasometer", "chimney")

  private def isUnderground(tags: Map[String, String]): Boolean =
    tags.get("location").contains("underground") || tags.get("building").contains("underground") || (MapFields.layer(tags).exists(_ < 0) && !tags.contains("building:levels") && !tags.contains("height"))

  private def ofOtherTags(tags: Map[String, String], area: Double): BuildingKind = {
    def isTall: Boolean = TagNumbers.metres(tags, "building:levels") > 3 || TagNumbers.metres(tags, "height") > 13

    if (tags.get("man_made").exists(kind => kind == "silo" || kind == "storage_tank" || kind == "gasometer")) BuildingKind.Industrial
    else if (tags.get("man_made").exists(towers.contains) || tags.get("tower:type").nonEmpty) BuildingKind.Tower
    else if (tags.get("amenity").contains("place_of_worship")) BuildingKind.Church
    else if (tags.contains("shop") || tags.contains("office") || tags.get("tourism").exists(kind => kind == "hotel" || kind == "hostel" || kind == "guest_house") || tags.get("amenity").exists(eating.contains)) BuildingKind.Commercial
    else if (tags.contains("amenity") || tags.contains("tourism") || tags.contains("historic") || tags.get("leisure").nonEmpty) BuildingKind.Civic
    else if (area < 45 && !isTall) BuildingKind.Shed
    else if (area < 180 && !isTall) BuildingKind.House
    else BuildingKind.Apartments
  }

  private val eating = Vector("restaurant", "cafe", "bar", "pub", "fast_food", "bank", "pharmacy")

  /** null for what says nothing of the ground */
  def area(tags: Map[String, String]): AreaKind | Null = {
    if (isUnderRoof(tags)) return null
    ofLeisure(tags.getOrElse("leisure", "")).orElse(ofNatural(tags.getOrElse("natural", ""))).orElse(ofPlace(tags)).orElse(ofLanduse(tags.getOrElse("landuse", ""))).orNull
  }

  private def isUnderRoof(tags: Map[String, String]): Boolean =
    tags.get("location").exists(where => where == "underground" || where == "indoor" || where == "rooftop") || tags.get("parking").exists(how => how == "underground" || how == "multi-storey" || how == "rooftop") ||
      tags.get("indoor").exists(_ != "no")

  private def ofPlace(tags: Map[String, String]): Option[AreaKind] = {
    def has(key: String, values: String*): Boolean = tags.get(key).exists(values.contains(_))
    if (has("man_made", "bridge")) Some(AreaKind.Bridge)
    else if (has("man_made", "pier", "breakwater", "groyne")) Some(AreaKind.Pier)
    else if (has("amenity", "parking", "parking_space")) Some(AreaKind.Parking)
    else if (has("amenity", "grave_yard")) Some(AreaKind.Cemetery)
    else if (has("place", "square") || has("highway", "pedestrian", "footway", "steps", "platform") || has("railway", "platform") || has("public_transport", "platform") || has("amenity", "marketplace")) Some(AreaKind.Square)
    else if (has("area:highway", "footway", "pedestrian", "steps", "sidewalk", "traffic_island", "cycleway", "path")) Some(AreaKind.Square)
    else if (tags.contains("area:highway") || has("highway", "service", "residential", "living_street", "unclassified")) Some(AreaKind.Roadway)
    else None
  }

  private def ofLeisure(value: String): Option[AreaKind] = value match {
    case "park" | "dog_park" | "nature_reserve" => Some(AreaKind.Park)
    case "garden" => Some(AreaKind.Garden)
    case "pitch" | "track" => Some(AreaKind.Pitch)
    case "playground" => Some(AreaKind.Playground)
    case "golf_course" | "common" => Some(AreaKind.Grass)
    case _ => None
  }

  private def ofNatural(value: String): Option[AreaKind] = value match {
    case "wood" => Some(AreaKind.Wood)
    case "scrub" | "heath" | "shrubbery" => Some(AreaKind.Scrub)
    case "grassland" => Some(AreaKind.Meadow)
    case "sand" | "beach" | "shingle" | "dune" => Some(AreaKind.Sand)
    case "bare_rock" | "scree" => Some(AreaKind.Rock)
    case "wetland" => Some(AreaKind.Wetland)
    case _ => None
  }

  private def ofLanduse(value: String): Option[AreaKind] = value match {
    case "residential" => Some(AreaKind.Residential)
    case "commercial" | "retail" | "religious" | "education" | "institutional" | "civic_admin" => Some(AreaKind.Commercial)
    case "industrial" | "garages" | "depot" => Some(AreaKind.Industrial)
    case "construction" | "brownfield" => Some(AreaKind.Construction)
    case "railway" => Some(AreaKind.Railway)
    case "forest" => Some(AreaKind.Wood)
    case "grass" | "village_green" | "recreation_ground" | "landscaping" => Some(AreaKind.Grass)
    case "flowerbed" => Some(AreaKind.FlowerBed)
    case "meadow" | "greenfield" => Some(AreaKind.Meadow)
    case "farmland" | "vineyard" | "orchard" | "plant_nursery" | "farmyard" => Some(AreaKind.Farmland)
    case "allotments" => Some(AreaKind.Garden)
    case "cemetery" => Some(AreaKind.Cemetery)
    case _ => None
  }

  /** null for what is dry or runs in a pipe */
  def water(tags: Map[String, String]): WaterKind | Null = {
    if (isInPipe(tags)) return null
    if (tags.get("amenity").contains("fountain")) return WaterKind.Basin
    val natural = tags.getOrElse("natural", "")
    // a bay is a name upon a sea or a lake that is told beside it
    if (natural == "water" || tags.contains("water") && natural.isEmpty) ofWater(tags.getOrElse("water", ""))
    else if (natural == Coast.tag) WaterKind.Sea
    else if (tags.get("waterway").exists(way => way == "riverbank" || way == "dock")) WaterKind.River
    else if (tags.get("leisure").contains("swimming_pool")) WaterKind.Basin
    else if (tags.get("landuse").exists(use => use == "basin" || use == "reservoir")) WaterKind.Lake
    else null
  }

  def isFountain(tags: Map[String, String]): Boolean = tags.get("amenity").contains("fountain") || tags.get("water").contains("fountain")

  def waterway(tags: Map[String, String]): WaterKind | Null =
    if (isInPipe(tags)) null else tags.getOrElse("waterway", "") match {
      case "river" => WaterKind.River
      case "canal" => WaterKind.Canal
      case "stream" | "ditch" | "drain" | "brook" => WaterKind.Stream
      case _ => null
    }

  private def ofWater(water: String): WaterKind = water match {
    case "river" | "rapids" | "oxbow" | "lock" => WaterKind.River
    case "canal" | "moat" | "ditch" => WaterKind.Canal
    case "stream" | "stream_pool" => WaterKind.Stream
    case "fountain" | "pool" | "reflecting_pool" => WaterKind.Basin
    case "sea" => WaterKind.Sea
    case _ => WaterKind.Lake
  }

  private def isInPipe(tags: Map[String, String]): Boolean =
    tags.get("tunnel").exists(_ != "no") || tags.get("location").exists(where => where == "underground" || where == "indoor") || tags.get("intermittent").contains("yes") || tags.get("indoor").exists(_ != "no")

  def row(tags: Map[String, String]): RowKind | Null = {
    if (tags.get("natural").contains("tree_row")) return RowKind.Trees
    if (tags.get("natural").contains("cliff")) return RowKind.Cliff
    tags.getOrElse("barrier", "") match {
      case "hedge" => RowKind.Hedge
      case "wall" => RowKind.Wall
      case "fence" | "handrail" | "chain" => RowKind.Fence
      case "city_wall" => RowKind.CityWall
      case "retaining_wall" => RowKind.RetainingWall
      case "guard_rail" | "jersey_barrier" => RowKind.GuardRail
      case _ => null
    }
  }

  def spot(tags: Map[String, String]): SpotKind | Null = {
    if (tags.get("indoor").exists(_ != "no") || tags.get("location").exists(where => where == "underground" || where == "indoor")) return null
    spotsByKey.iterator.flatMap((key, kinds) => tags.get(key).flatMap(kinds.get)).nextOption().getOrElse(if (tags.get("entrance").exists(_ != "no")) SpotKind.Entrance else null)
  }

  private val spotsByKey: Vector[(String, Map[String, SpotKind])] = Vector(
    "natural" -> Map("tree" -> SpotKind.Tree, "shrub" -> SpotKind.Shrub),
    "highway" -> Map("street_lamp" -> SpotKind.Lamp, "crossing" -> SpotKind.Crossing, "traffic_signals" -> SpotKind.TrafficLight, "stop" -> SpotKind.StopSign, "bus_stop" -> SpotKind.BusStop),
    "railway" -> Map("tram_stop" -> SpotKind.TramStop, "subway_entrance" -> SpotKind.SubwayEntrance, "tram_crossing" -> SpotKind.Crossing),
    "amenity" -> Map("bench" -> SpotKind.Bench, "waste_basket" -> SpotKind.WasteBasket, "fountain" -> SpotKind.Fountain, "bicycle_parking" -> SpotKind.BicycleParking, "shelter" -> SpotKind.Shelter),
    "barrier" -> Map("bollard" -> SpotKind.Bollard, "gate" -> SpotKind.Gate, "lift_gate" -> SpotKind.Gate),
    "man_made" -> Map("flagpole" -> SpotKind.Flagpole, "chimney" -> SpotKind.Chimney, "mast" -> SpotKind.Mast, "lamp" -> SpotKind.Lamp),
    "historic" -> Map("monument" -> SpotKind.Monument, "wayside_cross" -> SpotKind.Monument, "wayside_shrine" -> SpotKind.Monument),
    "tourism" -> Map("artwork" -> SpotKind.Monument),
    "building" -> Map("kiosk" -> SpotKind.Kiosk),
  )

  /** null for what is no street, is not built yet or is inside of a house */
  def street(tags: Map[String, String]): StreetKind | Null = {
    if (tags.get("indoor").contains("yes") || tags.contains("level") && tags.get("highway").contains("corridor")) return null
    tags.getOrElse("highway", "") match {
      case "motorway" | "motorway_link" => StreetKind.Motorway
      case "trunk" | "trunk_link" => StreetKind.Trunk
      case "primary" | "primary_link" => StreetKind.Primary
      case "secondary" | "secondary_link" => StreetKind.Secondary
      case "tertiary" | "tertiary_link" => StreetKind.Tertiary
      case "residential" | "unclassified" | "road" => StreetKind.Residential
      case "living_street" => StreetKind.LivingStreet
      case "service" | "busway" | "bus_guideway" | "raceway" => StreetKind.Service
      case "pedestrian" => StreetKind.Pedestrian
      case "track" => StreetKind.Track
      case "cycleway" => StreetKind.Cycleway
      case "footway" => ofFootway(tags.getOrElse("footway", ""))
      case "path" | "bridleway" => if (tags.contains("footway")) ofFootway(tags("footway")) else StreetKind.Path
      case "steps" => StreetKind.Steps
      case _ => null
    }
  }

  def isSidewalk(tags: Map[String, String]): Boolean = {
    val kind = street(tags)
    kind != null && kind == StreetKind.Sidewalk
  }

  private def ofFootway(footway: String): StreetKind = footway match {
    case "sidewalk" => StreetKind.Sidewalk
    case "crossing" | "traffic_island" => StreetKind.Crossing
    case _ => StreetKind.Footway
  }

  /** null for what is no track with trains on it */
  def rail(tags: Map[String, String]): RailKind | Null = tags.getOrElse("railway", "") match {
    case "tram" => RailKind.Tram
    case "rail" | "light_rail" | "narrow_gauge" | "preserved" | "monorail" => RailKind.Train
    case "subway" => RailKind.Subway
    case "funicular" => RailKind.Funicular
    case _ => null
  }

  /** null where the map tells none */
  def surface(tags: Map[String, String]): StreetSurface | Null = tags.getOrElse("surface", "").takeWhile(_ != ':') match {
    case "asphalt" | "paved" | "chipseal" | "tartan" | "rubber" => StreetSurface.Asphalt
    case "concrete" => StreetSurface.Concrete
    case "sett" | "cobblestone" | "unhewn_cobblestone" | "bricks" | "brick" => StreetSurface.Sett
    case "paving_stones" | "stone" | "tiles" | "stepping_stones" | "granite" => StreetSurface.PavingStones
    case "gravel" | "fine_gravel" | "compacted" | "pebblestone" | "unpaved" | "rock" => StreetSurface.Gravel
    case "dirt" | "ground" | "earth" | "mud" | "clay" | "woodchips" => StreetSurface.Dirt
    case "sand" => StreetSurface.Sand
    case "grass" | "grass_paver" | "artificial_turf" => StreetSurface.Grass
    case "wood" => StreetSurface.Wood
    case "metal" | "metal_grid" => StreetSurface.Metal
    case _ => null
  }

  /** null where the map tells none; the rarer ones as the nearest of those that a [[RoofShape]] has */
  def roofShape(tags: Map[String, String]): RoofShape | Null = tags.getOrElse("roof:shape", tags.getOrElse("building:roof:shape", "")) match {
    case "flat" => RoofShape.Flat
    case "skillion" | "lean_to" | "shed" => RoofShape.Skillion
    case "gabled" | "pitched" | "saltbox" | "double_saltbox" | "cross_gabled" | "gabled_height_moved" | "triple_skillion" | "crosspitched" => RoofShape.Gabled
    case "half-hipped" | "half_hipped" => RoofShape.HalfHipped
    case "hipped" | "side_hipped" | "side_half-hipped" | "hipped-and-gabled" | "many" | "complex" => RoofShape.Hipped
    case "pyramidal" | "cone" | "conical" | "spire" => RoofShape.Pyramidal
    case "gambrel" => RoofShape.Gambrel
    case "mansard" => RoofShape.Mansard
    case "dome" => RoofShape.Dome
    case "onion" => RoofShape.Onion
    case "round" | "barrel" => RoofShape.Round
    case "sawtooth" => RoofShape.Sawtooth
    case _ => null
  }

  /** by `roof:material`; null where the map tells none */
  def roofMaterial(tags: Map[String, String]): RoofMaterial | Null = tags.getOrElse("roof:material", "") match {
    case "roof_tiles" | "tile" | "tiles" | "clay" => RoofMaterial.Tiles
    case "slate" | "stone" | "asbestos" | "eternit" => RoofMaterial.Slates
    case "asphalt_shingle" | "wood" => RoofMaterial.Shingles
    case "metal" | "metal_sheet" | "tin" | "zinc" | "steel" | "stainless_steel" | "aluminium" | "lead" => RoofMaterial.Metal
    case "copper" => RoofMaterial.Copper
    case "gold" => RoofMaterial.Gold
    case "glass" => RoofMaterial.Glass
    case "grass" | "plants" | "green" => RoofMaterial.Grass
    case "thatch" | "reed" => RoofMaterial.Thatch
    case "concrete" => RoofMaterial.Concrete
    case "tar_paper" | "gravel" | "bitumen" | "asphalt" => RoofMaterial.Felt
    case _ => null
  }
}
