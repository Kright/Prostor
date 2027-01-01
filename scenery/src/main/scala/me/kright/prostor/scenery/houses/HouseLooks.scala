package me.kright.prostor.scenery.houses

import me.kright.gametools.mathutil.MathUtil
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.*
import me.kright.prostor.scenery.{HouseLook, HouseStyle, RoofStuff}

import scala.collection.immutable.ArraySeq

/** Chooses for each house of a cell what it looks like, by what the map tells, by its kind, height and size, and by what stands around: an old town is of plaster under tiles, a district of blocks of plates under flat roofs. */
final class HouseLooks(plan: RegionCell) {
  private val large = plan.buildings.filter(house => house.shape.area > 60 && house.kind != BuildingKind.Shed)
  /** the share of roofs that slope, by which an old town is known */
  private val sloping: Double = if (large.isEmpty) 0.5 else large.count(_.roof != RoofShape.Flat).toDouble / large.length
  private val usualHeight: Double = if (large.isEmpty) 8 else large.map(_.height).sorted.apply(large.length / 2)
  /** the mean size of a house where families live, m² */
  private val usualArea: Double = if (large.isEmpty) 150 else large.map(_.shape.area).sorted.apply(large.length / 2)
  private val custom: WallCustom = WallCustom.at(plan.place)

  /** a town of houses side by side, where shops are at the foot of many */
  val isDense: Boolean = usualHeight > 10 && large.length > 60

  /** where even the walls of the town have a roof, else null */
  val tilesOfWalls: LinearColor | Null = if (sloping > 0.5 && !custom.hasPlates) custom.tiles(0) else null

  /** high houses under flat roofs, as in New York */
  val isOfTowers: Boolean = !custom.hasPlates && usualHeight > 18 && sloping < 0.35

  /** by [[Building.whole]]: who comes to a town looks at these. Of small ones every second is dark, and of palaces more, for an old town may have fifty. */
  private val sights: Set[Long] =
    plan.buildings.filter(HouseLooks.isSeen).groupBy(_.whole).filter { (whole, parts) =>
      parts.exists(_.kind == BuildingKind.Monument) || parts.map(_.height).max > 24 || parts.map(_.shape.area).sum > 2500 || new HouseChance(whole).of(14) < (if (parts.exists(_.role == BuildingRole.Palace)) 0.3 else 0.5)
    }.keySet

  def of(house: Building): HouseLook = {
    val chance = new HouseChance(house.whole)
    val style = styleOf(house, chance)
    val roof = roofOf(house, style, chance)
    val (told, ofRoof) = (if (house.colour == null && house.material == WallMaterial.StainlessSteel) HouseLooks.steel else house.colour, house.roofColour)
    // a monument is of the stone of churches
    val wall = if (told != null) HouseLooks.painted(told) else HouseLooks.wallOf(if (house.kind == BuildingKind.Monument) HouseStyle.Fortress else style, chance, custom)
    val roofColor = {
      if (roof == RoofStuff.Gold) roof.color
      else if (ofRoof != null) HouseLooks.varied(HouseLooks.weathered(ofRoof, roof, custom, chance), chance)
      else HouseLooks.aged(HouseLooks.roofColor(roof, house.roofMaterial, custom, chance), chance)
    }
    HouseLook(style, wall, isTold = told != null, roof, roofColor, isSight = sights(house.whole))
  }

  private def styleOf(house: Building, chance: HouseChance): HouseStyle = {
    val levels = Math.max(house.levels, 1)
    val isPitched = house.roof != RoofShape.Flat && house.roof != RoofShape.Skillion
    val of = {
      if (house.kind == BuildingKind.Greenhouse) HouseStyle.Greenhouse
      else if (house.kind == BuildingKind.Monument) HouseStyle.Blank
      else if (house.role == BuildingRole.Fort || house.role == BuildingRole.Tower) HouseStyle.Fortress
      else if (house.role == BuildingRole.Palace) HouseStyle.Palace
      else house.kind match {
        case BuildingKind.Church => HouseStyle.Church
        case BuildingKind.Tower =>
          if (house.role == BuildingRole.Windowless) HouseStyle.Blank
          else if (house.height < (if (isPitched) 90 else 45)) HouseStyle.Fortress
          else ofTown(house, levels, isPitched, chance)
        case BuildingKind.Industrial if isPitched && sloping > 0.6 && house.shape.area < 700 => if (chance.of(2) < 2 * custom.ofBeams) HouseStyle.Timbered else if (chance.of(2) > 1 - custom.ofBrick) HouseStyle.Brick else HouseStyle.OldPlaster
        case BuildingKind.Industrial => if (levels > 3) HouseStyle.Offices else HouseStyle.Hall
        case BuildingKind.Shed if house.role == BuildingRole.Garages => HouseStyle.Garages
        case BuildingKind.Shed | BuildingKind.Canopy => HouseStyle.Blank
        case BuildingKind.House =>
          val c = chance.of(1)
          if (isSmallAndOld(house, levels, isPitched) && chance.of(2) < custom.ofBeams) HouseStyle.Timbered
          else if (c < custom.ofWood && levels <= 3) HouseStyle.Wooden
          else if (c < custom.ofWood + custom.ofBrick) HouseStyle.BrickCottage
          else if (usualArea > 200 && usualHeight > 9 && sloping > 0.5) HouseStyle.OldPlaster
          else HouseStyle.Cottage
        case _ => ofTown(house, levels, isPitched, chance)
      }
    }
    // what it is made of may contradict
    house.material match {
      case WallMaterial.Brick if of != HouseStyle.Fortress && of != HouseStyle.Church => if (house.kind == BuildingKind.House) HouseStyle.BrickCottage else HouseStyle.Brick
      case WallMaterial.Glass => if (levels > 3 || house.kind != BuildingKind.Greenhouse) HouseStyle.Curtain else of
      case WallMaterial.Timbered => HouseStyle.Timbered
      case WallMaterial.Panels => HouseStyle.Panels
      case WallMaterial.Metal if levels < 4 => HouseStyle.Hall
      case WallMaterial.StainlessSteel => HouseStyle.Blank
      case WallMaterial.Stone if of == HouseStyle.OldPlaster || of == HouseStyle.Brick => HouseStyle.Palace
      case _ => of
    }
  }

  /** where beams may show: not on a palace, nor on a block of flats */
  private def isSmallAndOld(house: Building, levels: Int, isPitched: Boolean): Boolean =
    isPitched && levels <= 4 && house.shape.area < 260 && usualHeight < 13 && !HouseLooks.isOfToday(house)

  private def ofTown(house: Building, levels: Int, isPitched: Boolean, chance: HouseChance): HouseStyle = {
    val c = chance.of(2)
    val isOffice = house.kind == BuildingKind.Commercial
    if (levels >= 22) {
      if (c < 0.36) HouseStyle.Curtain else if (c < 0.52) HouseStyle.Offices else if (c < 0.86) HouseStyle.Piers else HouseStyle.Brick
    } else if (house.kind == BuildingKind.Civic) {
      if (isPitched || sloping > 0.6) HouseStyle.Palace else if (c < 0.5) HouseStyle.Offices else HouseStyle.Brick
    } else if (levels >= 9) {
      if (isPitched) HouseStyle.Palace
      else if (custom.hasPlates && !isOffice) if (c < 0.72) HouseStyle.Panels else if (c < 0.9) HouseStyle.Brick else HouseStyle.Modern
      else if (isOffice) if (c < 0.4) HouseStyle.Curtain else if (c < 0.7) HouseStyle.Offices else HouseStyle.Piers
      else if (usualHeight > 28) if (c < 0.42) HouseStyle.Piers else if (c < 0.76) HouseStyle.Brick else if (c < 0.88) HouseStyle.Offices else HouseStyle.Curtain
      else if (c < 0.6) HouseStyle.Panels else HouseStyle.Modern
    } else if (isPitched) {
      if (isOffice && chance.of(3) < 0.25) HouseStyle.Palace else if (isSmallAndOld(house, levels, isPitched) && c < custom.ofBeams) HouseStyle.Timbered else if (c > 1 - custom.ofBrick) HouseStyle.Brick else HouseStyle.OldPlaster
    } else if (isDense && sloping > 0.6) {
      // nobody guesses a new house into an old town
      if (!HouseLooks.isOfToday(house)) if (c > 1 - custom.ofBrick) HouseStyle.Brick else HouseStyle.OldPlaster else if (isOffice) HouseStyle.Offices else HouseStyle.Modern
    } else if (sloping > 0.6) {
      // a flat house in an old town is of today, or stands in a yard
      if (levels <= 2) HouseStyle.OldPlaster else if (isOffice) HouseStyle.Offices else if (c < 0.6) HouseStyle.Modern else HouseStyle.OldPlaster
    } else if (isOffice) if (c < 0.45) HouseStyle.Offices else if (c < 0.7) HouseStyle.Brick else HouseStyle.Modern
    else if (custom.hasPlates) if (c < 0.5) HouseStyle.Panels else if (c < 0.8) HouseStyle.Brick else HouseStyle.Modern
    else if (usualHeight > 28) if (c < 0.7) HouseStyle.Brick else HouseStyle.Piers
    else if (c < 0.4) HouseStyle.Brick else HouseStyle.Modern
  }

  private def roofOf(house: Building, style: HouseStyle, chance: HouseChance): RoofStuff = {
    val isFlat = house.roof == RoofShape.Flat
    val material = house.roofMaterial
    val c = chance.of(5)
    if (HouseLooks.isGold(house.roofColour) && !isFlat) RoofStuff.Gold
    else if (style == HouseStyle.Greenhouse) RoofStuff.Panes
    else if (material != null && !house.isRoofMaterialGuessed) RoofStuff.of(material)
    else if (house.kind == BuildingKind.Monument && isFlat) RoofStuff.Concrete
    else if (isFlat) {
      if (style == HouseStyle.Modern && c > 0.96 && house.shape.area < 2500) RoofStuff.Lawn else if (material == RoofMaterial.Concrete || c > 0.85) RoofStuff.Concrete else RoofStuff.Gravel
    }
    // on a setback of a tower nobody lays tiles
    else if (house.height > 40 && house.kind != BuildingKind.Church && house.roofColour == null) if (c < 0.7) RoofStuff.Metal else RoofStuff.Copper
    else house.roof match {
      case RoofShape.Dome | RoofShape.Onion => if (custom.hasPlates && house.kind == BuildingKind.Church && c < 0.5) RoofStuff.Gold else RoofStuff.Copper
      case RoofShape.Round | RoofShape.Sawtooth => RoofStuff.Metal
      case RoofShape.Pyramidal if house.height > 25 => if (c < 0.4) RoofStuff.Copper else RoofStuff.Slates
      case _ if material != null => if (c < 0.92) RoofStuff.of(material) else if (material == RoofMaterial.Tiles) RoofStuff.Slates else RoofStuff.Metal
      case _ if house.kind == BuildingKind.Industrial || house.kind == BuildingKind.Canopy || custom.hasPlates => RoofStuff.Metal
      case _ => RoofStuff.Tiles
    }
  }
}


private object HouseLooks {
  private val steel = WallCustom.colors(0xb4b8ba).head
  private val pale = WallCustom.colors(0xd6cfbe, 0xc9bfa9, 0xbdb6a8, 0xccc4ae, 0xb7b2a8)
  private val plates = WallCustom.colors(0xbdb9ae, 0xb0aca2, 0xc7c0b0, 0xa9aeb0, 0xbfb29c, 0xb5bcb6)
  private val today = WallCustom.colors(0xd9d7d0, 0xc9c3b6, 0xb9b0a2, 0xa8a49c, 0xd2c8b4, 0x9c8f82, 0xc2ada0)
  private val concretes = WallCustom.colors(0xaaa69c, 0x9b9a96, 0xb7b0a2, 0x8c8b88, 0xc0bbb0)
  private val glasses = WallCustom.colors(0x5f87a3, 0x4a7391, 0x8b9a9c, 0x6c918b, 0x7f9fb4, 0x46535c, 0x7f9f9b, 0x3f6079)
  private val towers = WallCustom.colors(0xc4b69c, 0xb3a78f, 0xa89a86, 0xbcb3a4, 0x9c8a78, 0xcabfa9)
  private val sheets = WallCustom.colors(0xa9adae, 0x8f999d, 0xb8b6ae, 0x7c8a94, 0xa39c8c, 0xc4c6c4)
  private val stones = WallCustom.colors(0x9d9280, 0xa89c86, 0x8d8576, 0xb0a48c)

  /** what people go to see, by what it is */
  def isSeen(house: Building): Boolean = house.role match {
    case BuildingRole.Fort | BuildingRole.Palace | BuildingRole.Tower | BuildingRole.Obelisk | BuildingRole.Column => true
    case BuildingRole.Windowless | BuildingRole.Garages => false
    case null => house.kind == BuildingKind.Church || house.kind == BuildingKind.Monument && house.height > 3 || house.kind == BuildingKind.Tower && house.height < 110
  }

  /** by its year, if that is known */
  def isOfToday(house: Building): Boolean = house.yearBuilt > 1945

  def wallOf(style: HouseStyle, chance: HouseChance, custom: WallCustom): LinearColor = {
    val among = style match {
      case HouseStyle.OldPlaster | HouseStyle.Cottage | HouseStyle.Blank => custom.plasters
      case HouseStyle.Palace => pale
      case HouseStyle.Timbered => pale
      case HouseStyle.Brick | HouseStyle.BrickCottage | HouseStyle.Garages => custom.bricks
      case HouseStyle.Wooden => custom.boards
      case HouseStyle.Panels => plates
      case HouseStyle.Modern => today
      case HouseStyle.Offices => concretes
      case HouseStyle.Curtain | HouseStyle.Greenhouse => glasses
      case HouseStyle.Piers => towers
      case HouseStyle.Hall => sheets
      case HouseStyle.Church | HouseStyle.Belfry => if (custom.hasPlates) pale else stones
      case HouseStyle.Fortress => stones
    }
    varied(among((chance.of(7) * among.length).toInt), chance)
  }

  /** no two houses are of one shade */
  def varied(color: LinearColor, chance: HouseChance): LinearColor = {
    val light = 0.86 + 0.28 * chance.of(8)
    val warm = 0.05 * (chance.of(9) - 0.5)
    LinearColor(color.r * light * (1 + warm), color.g * light, color.b * light * (1 - warm))
  }

  private val sheetsOfRoofs = ArraySeq(RoofStuff.Metal.color, LinearColor(0.20, 0.205, 0.205), LinearColor(0.12, 0.125, 0.13), LinearColor(0.10, 0.045, 0.032), LinearColor(0.055, 0.085, 0.062))
  private val shingles = ArraySeq(LinearColor(0.085, 0.080, 0.075), LinearColor(0.115, 0.095, 0.075), LinearColor(0.065, 0.066, 0.070), LinearColor(0.135, 0.125, 0.110))

  private def roofColor(stuff: RoofStuff, material: RoofMaterial | Null, custom: WallCustom, chance: HouseChance): LinearColor = {
    def among(colors: ArraySeq[LinearColor]): LinearColor = colors((chance.of(10) * colors.length).toInt)

    if (stuff == RoofStuff.Metal && custom.hasPlates) among(sheetsOfRoofs)
    else if (stuff == RoofStuff.Slates && material == RoofMaterial.Shingles) among(shingles)
    else if (stuff == RoofStuff.Tiles) if (material == RoofMaterial.DarkTiles) LinearColor(0.055, 0.055, 0.058) else among(custom.tiles)
    else if (material == RoofMaterial.Thatch) LinearColor(0.15, 0.115, 0.07)
    else stuff.color
  }

  /** soot and moss make a roof darker and greyer, each its own way */
  private def aged(color: LinearColor, chance: HouseChance): LinearColor = {
    val age = 0.55 * chance.of(11) * chance.of(12) * 2
    val light = chance.between(13, 0.72, 1.30)
    def of(channel: Double, old: Double): Double = MathUtil.interpolate(channel, old, Math.min(age, 0.8)) * light
    // what was light goes grey, not black
    val old = Math.clamp(color.g / 0.06, 1.0, 1.8)
    LinearColor(of(color.r, 0.105 * old), of(color.g, 0.088 * old), of(color.b, 0.072 * old))
  }

  private def isGold(color: LinearColor | Null): Boolean =
    color != null && color.r > 0.45 && color.g > 0.3 * color.r && color.g < 0.85 * color.r && color.b < 0.2 * color.r

  private def isRed(color: LinearColor): Boolean = color.r > 1.5 * color.g && color.r > 1.5 * color.b

  /** Copper is green of its patina, which is a dull thing, and bricks and tiles are darker than the names of their colours. */
  private def weathered(color: LinearColor, stuff: RoofStuff, custom: WallCustom, chance: HouseChance): LinearColor = {
    val isGreen = color.g > 1.05 * color.r && color.g >= 0.95 * color.b
    val calm = calmed(color, most = if (isGreen) 0.115 else if (isRed(color)) 0.095 else 0.22)
    // who writes "red" of a roof means tiles
    if (!isRed(color)) calm else {
      val red = LinearColor(0.5 * calm.r + 0.085, 0.4 * calm.g + 0.034, 0.3 * calm.b + 0.018)
      // and in the south the tiles that all have, or one roof would shine out of a town
      if (stuff != RoofStuff.Tiles || custom.tiles != WallCustom.terracotta) red else LinearColor.interpolate(red, roofColor(stuff, null, custom, chance), 0.7)
    }
  }

  private def painted(color: LinearColor): LinearColor = calmed(color, most = if (isRed(color)) 0.13 else 0.5)

  /** The map has names of colours, and pure white or mint is on no house: they are drawn to grey and into the range of paints. Red and brown may be stronger than green and blue.
   *
   * @param most the brightest that is believed */
  def calmed(color: LinearColor, most: Double): LinearColor = {
    val grey = 0.2126 * color.r + 0.7152 * color.g + 0.0722 * color.b
    val light = Math.clamp(grey, 0.03, most) / Math.max(grey, 1e-3)
    val (least, highest) = (Math.min(color.r, Math.min(color.g, color.b)), Math.max(color.r, Math.max(color.g, color.b)))
    val saturation = 1 - least / Math.max(highest, 1e-3)
    val isWarm = color.r >= color.g && color.g >= 0.9 * color.b
    val kept = Math.min(0.85, (if (isWarm) 0.75 else 0.28) / Math.max(saturation, 1e-3))
    def of(channel: Double): Double = Math.clamp(MathUtil.interpolate(grey, channel, kept) * light, 0.01, 0.6)
    LinearColor(of(color.r), of(color.g), of(color.b))
  }
}
