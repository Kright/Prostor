package me.kright.prostor.scenery.green

import me.kright.prostor.region.site.{AlongLine, CellSite, Chance, GroundUse}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Trees of a cell: first those that the map has, then those that people would have planted where it is silent.
 *
 * @param isDry     whether they are those of a dry summer
 * @param hasBushes else trees alone */
final class TreePlanner(site: CellSite, isDry: Boolean, hasBushes: Boolean = true) {
  private val kinds = if (isDry) TreeKinds.ofDryLand else TreeKinds.usual
  import kinds.*
  import CityTree.*
  import TreePlanner.*
  import site.{plan, use}

  private val found = ArrayBuffer.empty[StandingTree]
  private val crowns = new CrownGrid(plan.square)
  /** whether the map tells trees around: then it tells all of them */
  private val told = new CrownGrid(plan.square)

  for (spot <- plan.spots if spot.kind == SpotKind.Tree || spot.kind == SpotKind.Shrub) addSpot(spot)
  for (row <- plan.rows if row.kind == RowKind.Trees) addRow(row)
  for (street <- plan.streets if !street.isTunnel && !street.isBridge && !street.isPassage) addAlong(street)
  addWild()
  if (hasBushes) addBushes()

  def trees: ArraySeq[StandingTree] = found.to(ArraySeq)

  private def addSpot(spot: RegionSpot): Unit = {
    val tree = if (spot.kind == SpotKind.Shrub) (if (Chance.at(spot.place, "shrub") < 0.5) ofBushes(0) else ofBushes(1)) else treeOf(spot.species, spot.leaves, spot.place, ofParks)
    val scale = Math.clamp(if (spot.height > 0) spot.height / tree.kind.height else ageAt(spot.place), 0.3, 1.6)
    val place = site.freeNear(spot.place, radius = 0.1, toHouse = 0.6)
    this.told.add(spot.place, 12)
    if (place != null && site.contains(place)) add(tree, place, scale, isTold = true)
  }

  private def addRow(row: RegionRow): Unit = {
    val tree = treeOf(row.species, row.leaves, row.line.points(0), ofStreets)
    val scale = Math.clamp(if (row.isHeightGuessed) 0.85 else row.height / tree.kind.height, 0.3, 1.5)
    AlongLine.every(row.line, from = 2, step = Math.max(5.0, tree.kind.crownRadius * scale * 1.5)) { (_, at, _) =>
      told.add(at, 12)
      val place = site.freeNear(at, radius = 0.1, toHouse = 0.6)
      if (place != null && site.contains(place)) add(tree, place, scale * (0.88 + 0.24 * Chance.at(place, "row")), isTold = true)
    }
  }

  /** where the pavement has room for them, a kind for a street */
  private def addAlong(street: Street): Unit = {
    val share = street.kind match {
      case StreetKind.Primary | StreetKind.Secondary | StreetKind.Trunk => 0.7
      case StreetKind.Tertiary | StreetKind.Residential => 0.55
      case StreetKind.Pedestrian => 0.3
      case _ => 0
    }
    val name = if (street.name.isEmpty) street.id >> 2 else street.name.hashCode.toLong
    if (Chance.of(name, "has trees") < share && !GroundUse.isFast(street)) {
      val tree = ofStreets((Chance.of(name, "tree") * ofStreets.length).toInt)
      val age = 0.55 + 0.4 * Chance.of(name, "age")
      val step = Math.max(7.0, tree.kind.crownRadius * age * 2.1)
      for (side <- Array(-1.0, 1.0)) AlongLine.every(street.line, from = 4 + 3 * side, step) { (_, on, way) =>
        val place = on + way.right * (side * (street.width / 2 + 1.1))
        // the crown reaches over the carriageway, not into windows
        if (site.contains(place) && Chance.at(place, "gap") < 0.86 && use.isFree(place, radius = 0.2, toHouse = tree.kind.crownRadius * age * 0.62) && !told.isNear(place, 8) && use.fastRoads.metres(place) > verge)
          addApart(tree, place, age * (0.88 + 0.24 * Chance.at(place, "size")), share = 0.6)
      }
    }
  }

  /** where something else is near */
  private def isEdge(place: GroundPoint): Boolean = {
    val area = use.areaAt(place)
    around.exists(off => use.areaAt(place + off) != area)
  }

  /** gardens, courts, parks, woods, and what comes by itself where nobody plants */
  private def addWild(): Unit = eachSquare(spacing = 5.5, "wild") { place =>
    val area = use.areaAt(place)
    val luck = Chance.at(place, "wild")
    def clump = clumpAt(place)
    // a court: houses around and no street
    val isCourt = area == null && use.houses.metres(place) < 22 && use.roads.metres(place) > 9 && use.paths.metres(place) > 2
    val ofArea = if (isCourt) 0.34 else if (area == AreaKind.Construction && isEdge(place)) 0.3 else density(area)
    def isKnown = area != null && area != AreaKind.Wood && told.isNear(place, 8)
    def grows(chance: Double): Boolean = luck < chance && (luck < chance * 0.12 || !isKnown)
    // what is dear is asked last, for most places have none
    val isTree = if (use.fastRoads.metres(place) < verge) false else if (area == null || area == AreaKind.Grass || area == AreaKind.Residential || area == AreaKind.Park)
      luck < ofArea * 1.65 && grows(ofArea * (0.35 + 1.3 * clump)) || luck < 0.55 && area != AreaKind.Park && slopeAt(place) > 0.3 && grows(0.55)
    else grows(ofArea)
    if (isTree) {
      val tree = wildTree(area, place)
      val scale = ageAt(place) * (if (area == AreaKind.Wood) 1.1 else if (isWaste(area)) 0.45 else 0.9)
      val radius = tree.kind.crownRadius * scale
      if (use.isFree(place, radius = 0.6, toHouse = Math.max(1.5, radius * 0.7)) && (area == AreaKind.Wood || use.roads.metres(place) > 3) && isOffTracks(area, place))
        addApart(tree, place, scale, share = if (area == AreaKind.Wood) 0.42 else 0.66)
    }
  }

  /** trains go there, and a wood beside a line is told by the map */
  private def isOffTracks(area: AreaKind | Null, place: GroundPoint): Boolean = area != AreaKind.Railway || use.rails.metres(place) > 4

  /** from 0 to 1, high in groups some 60 m apart */
  private def clumpAt(place: GroundPoint): Double = 0.5 + 0.5 * Math.sin(place.x * 0.047 + 1.9 * Math.sin(place.z * 0.029)) * Math.sin(place.z * 0.053 + 1.4 * Math.sin(place.x * 0.037))

  private def addBushes(): Unit = eachSquare(spacing = 3.7, "bush") { place =>
    val area = use.areaAt(place)
    val chance = area match {
      case AreaKind.Scrub => 0.75
      case AreaKind.Garden => 0.22
      case AreaKind.Residential => 0.16
      case AreaKind.Park | AreaKind.Cemetery => 0.06
      case AreaKind.Wood => 0.1
      case AreaKind.Grass | AreaKind.Playground | AreaKind.Commercial => 0.05
      case AreaKind.Construction => if (isEdge(place)) 0.45 else 0.05
      case AreaKind.Railway => if (clumpAt(place) > 0.66) 0.4 else 0.02
      case null => if (slopeAt(place) > 0.3) 0.3 else 0.06
      case _ => 0
    }
    // by walls and fences there are more
    val nearWall = use.houses.metres(place) < 3.5 || use.rows.metres(place) < 1.5
    if (Chance.at(place, "bush") < (if (nearWall) chance * 2 else chance) && use.isFree(place, radius = 1.0, toHouse = 1.0) && use.roads.metres(place) > 2.8 && use.fastRoads.metres(place) > verge && isOffTracks(area, place)) {
      val tree = if (Chance.at(place, "which bush") < 0.62) ofBushes(0) else ofBushes(1)
      found += standing(tree, place, (if (isWaste(area)) 0.3 else 0.5) + 0.6 * Chance.at(place, "bush size"))
    }
  }

  /** a place in each square of a grid that lies alike over all cells */
  private def eachSquare(spacing: Double, about: String)(take: GroundPoint => Unit): Unit = {
    val cell = plan.square
    for (column <- Math.floor(cell.west / spacing).toInt to Math.floor(cell.east / spacing).toInt; row <- Math.floor(cell.north / spacing).toInt to Math.floor(cell.south / spacing).toInt) {
      val corner = GroundPoint(column * spacing, row * spacing)
      val place = corner + GroundPoint(0.1 + 0.8 * Chance.at(corner, about), 0.1 + 0.8 * Chance.at(corner, "beside")) * spacing
      if (site.contains(place)) take(place)
    }
  }

  private def wildTree(area: AreaKind | Null, place: GroundPoint): CityTree = {
    val kinds = area match {
      case AreaKind.Wood => ofWoods
      case AreaKind.Park | AreaKind.Grass => ofParks
      case AreaKind.Garden | AreaKind.Residential => ofGardens
      case AreaKind.Cemetery => ofGraves
      case AreaKind.Construction | AreaKind.Railway => ofWaste
      case _ => ofCourts
    }
    oneOf(kinds, place)
  }

  /** those of a kind keep together, but not all */
  private def oneOf(kinds: Array[CityTree], place: GroundPoint): CityTree = {
    val group = GroundPoint(Math.floor(place.x / 38), Math.floor(place.z / 38))
    val luck = if (Chance.at(place, "alone") < 0.45) Chance.at(group, "group") else Chance.at(place, "kind")
    // one that everybody looks at, here and there
    if (!isDry && Chance.at(place, "copper") < 0.012 && (kinds ne ofWoods) && (kinds ne ofStreets)) Copper else kinds((luck * kinds.length).toInt)
  }

  private def treeOf(species: String, leaves: LeafKind | Null, place: GroundPoint, usual: Array[CityTree]): CityTree = {
    val name = species.toLowerCase.nn
    val told = genera.find((genus, _) => name.startsWith(genus))
    if (told.nonEmpty) told.get._2
    else if (leaves == LeafKind.Needles) (if (Chance.at(place, "needles") < 0.5) ofNeedles(0) else ofNeedles(1))
    else oneOf(usual, place) match {
      case tree if leaves == LeafKind.Broad && tree.hasNeedles && tree != Thuja => ofStreets(0)
      case tree => tree
    }
  }

  /** @param share of both crowns together that the two trunks are apart at least */
  private def addApart(tree: CityTree, place: GroundPoint, scale: Double, share: Double): Unit =
    if (!crowns.isNear(place, tree.kind.crownRadius * scale, share)) add(tree, place, scale)

  private def add(tree: CityTree, place: GroundPoint, scale: Double, isTold: Boolean = false): Unit = {
    val made = standing(tree, place, scale).copy(isTold = isTold)
    crowns.add(place, made.crownRadius)
    found += made
  }

  private def standing(tree: CityTree, place: GroundPoint, scale: Double): StandingTree =
    StandingTree(tree, shape = (Chance.at(place, "shape") * tree.shapes).toInt, place, yaw = 2 * Math.PI * Chance.at(place, "yaw"), scale)

  /** few are very old, some are just planted */
  private def ageAt(place: GroundPoint): Double = {
    val luck = Chance.at(place, "age")
    0.5 + 0.62 * Math.sqrt(luck) + (if (luck > 0.93) 0.18 else 0)
  }

  private def slopeAt(place: GroundPoint): Double = {
    val heights = plan.heights
    Math.hypot(heights.bed(place.x + 3, place.z) - heights.bed(place.x - 3, place.z), heights.bed(place.x, place.z + 3) - heights.bed(place.x, place.z - 3)) / 6
  }
}


object TreePlanner {
  import CityTree.*

  /** metres beside a fast road where they mow */
  private inline val verge = 10.0
  private val around = Array(GroundPoint(8, 0), GroundPoint(-8, 0), GroundPoint(0, 8), GroundPoint(0, -8))

  private def isWaste(area: AreaKind | Null): Boolean = area == AreaKind.Construction || area == AreaKind.Railway

  /** chance of a tree on 30 m² */
  private def density(area: AreaKind | Null): Double = area match {
    case null => 0.10
    case AreaKind.Wood => 0.9
    case AreaKind.Park => 0.30
    case AreaKind.Garden => 0.30
    case AreaKind.Cemetery => 0.22
    case AreaKind.Residential => 0.20
    case AreaKind.Scrub => 0.12
    case AreaKind.Playground => 0.12
    case AreaKind.Wetland | AreaKind.Grass => 0.08
    case AreaKind.Commercial => 0.05
    case AreaKind.Industrial | AreaKind.Meadow | AreaKind.Railway | AreaKind.Construction => 0.02
    case _ => 0
  }

  private val genera = Array("tilia" -> Linden, "acer" -> Maple, "platanus" -> Plane, "aesculus" -> Chestnut, "quercus" -> Oak, "betula" -> Birch, "populus" -> Poplar, "salix" -> Willow, "picea" -> Spruce, "abies" -> Spruce,
    "larix" -> Spruce, "pinus" -> Pine, "cedrus" -> Pine, "prunus" -> Fruit, "malus" -> Fruit, "pyrus" -> Fruit, "sorbus" -> Fruit, "crataegus" -> Fruit, "magnolia" -> Fruit, "robinia" -> Locust, "gleditsia" -> Locust, "fraxinus" -> Locust,
    "sophora" -> Locust, "styphnolobium" -> Locust, "olea" -> Olive, "thuja" -> Thuja, "taxus" -> Thuja, "cupressus" -> Cypress, "juniperus" -> Thuja, "fagus" -> Oak, "ulmus" -> Linden, "carpinus" -> Linden)
}
