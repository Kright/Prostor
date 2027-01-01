package me.kright.prostor.scenery.houses

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{LinearColor, Uv}
import me.kright.prostor.region.*
import me.kright.prostor.region.surface.StandingRow
import me.kright.prostor.scenery.{CellDetail, HouseLook, HouseStyle, RoofStuff, WallStuff}

import scala.collection.immutable.ArraySeq

/** Builds the houses of a cell.
 *
 * @param mesh   to which they are added
 * @param change of the look that a house has by itself
 * @param below  metres that walls go on under the lowest ground at their corners */
final class HouseMaker(plan: RegionCell, detail: CellDetail, mesh: HouseMesh, change: (Building, HouseLook) => HouseLook = (_, usual) => usual, below: Double = 0.4) {
  private val heights = plan.heights
  private val parts = plan.buildings.groupBy(_.whole)
  private val houses = (if (detail == CellDetail.Far) plan.buildings else HousesApart.of(plan)).map { house =>
    if (hangsAlone(house)) lengthened(house, to = topBelow(house))
    else if (house.isRoofGuessed && house.roofHeight > 0 && bearsOthers(house)) house.copy(roof = RoofShape.Flat, roofHeight = 0)
    else house
  }
  private val feet: Array[Double] = houses.map(house => heights.land(house.foot.x, house.foot.z)).toArray
  private val neighbours = new HouseNeighbours(plan, houses, feet)
  private val looks = new HouseLooks(plan)

  /** @param isWanted whether one of those that this detail has is built */
  def build(isWanted: Building => Boolean = _ => true): Unit = {
    for (i <- houses.indices if isBuilt(houses(i)) && isWanted(houses(i))) build(i)
    mesh.isSight = false
    for (row <- StandingRow.of(plan)) new RowMaker(mesh, heights, detail, looks.tilesOfWalls, at => neighbours.isFree(-1, at, heights.land(at.x, at.z) + 3)).add(row)
  }

  private def isBuilt(house: Building): Boolean = detail match {
    case CellDetail.Near => true
    case CellDetail.Middle => house.shape.area > 12
    case CellDetail.Far => house.shape.area > 70 || house.height > 15
  }

  /** It begins high up and nothing is under it nor beside: the map left out what bears it. A tooth of a wall stands on a line, and a roof on posts. */
  private def hangsAlone(house: Building): Boolean = house.minHeight > 2.5 && house.kind != BuildingKind.Canopy && house.shape.area > 20 && {
    val shape = house.shape.toJts
    !plan.buildings.exists(other => (other ne house) && other.minHeight < house.minHeight - 0.5 && other.height > house.minHeight - 1 && other.shape.toJts.isWithinDistance(shape, 0.3))
  }

  private def lengthened(house: Building, to: Double): Building =
    house.copy(minHeight = to, levels = house.levels + Math.round((house.minHeight - to) / house.kind.levelHeight).toInt)

  /** of the parts of the same house under it, 0 for the ground */
  private def topBelow(house: Building): Double =
    parts(house.whole).iterator.filter(part => part.height < house.minHeight && part.shape.contains(house.shape.middle.x, house.shape.middle.z)).map(_.height).maxOption.getOrElse(0.0)

  /** other parts of the same house begin at its top: under a slope they would hang over the eaves */
  private def bearsOthers(house: Building): Boolean = parts.get(house.whole).exists(_.exists(isOn(_, house)))

  /** metres from where it begins to below the roof that it stands on: this lies lower than the top behind a parapet, and on a slope that the map tells */
  private def sunkOf(house: Building): Double =
    if (house.minHeight <= 0.6) 0.0 else parts.get(house.whole).flatMap(_.find(isOn(house, _))).fold(0.0)(lower => Math.min((if (lower.isRoofGuessed) 0.0 else lower.roofHeight) + 1, house.minHeight))

  private def isOn(part: Building, lower: Building): Boolean =
    part.minHeight > 0.6 && Math.abs(part.minHeight - lower.height) < 0.6 && lower.shape.contains(part.shape.middle.x, part.shape.middle.z)

  private def build(number: Int): Unit = {
    val told = houses(number)
    // under a figure lies a slab as wide as the outline
    val house = if (MonumentMaker.isFor(told)) told.copy(height = 0.2) else told
    val look = change(told, looks.of(house))
    mesh.isSight = look.isSight
    val chance = new HouseChance(house.whole)
    val foot = feet(number)
    val shape = HouseOutline.simplified(house.shape, detail match {
      case CellDetail.Near => 0.06
      case CellDetail.Middle => 0.35
      case CellDetail.Far => 2.5
    })
    val points = shape.corners
    val nextOf = shape.nextCorners
    val hangs = house.minHeight > 0.6
    val bottom = if (hangs) house.minHeight - sunkOf(house) else points.map(point => heights.bed(point.x, point.z)).min - foot - below
    val isNear = detail == CellDetail.Near
    val isFlat = house.roof == RoofShape.Flat || house.roofHeight <= 0.05
    val hasParapet = isFlat && (isNear && house.shape.area > 60 || detail == CellDetail.Middle && house.shape.area > 300) && house.kind != BuildingKind.Shed && house.kind != BuildingKind.Canopy && house.kind != BuildingKind.Monument
    val parapet = if (hasParapet && house.eaves - Math.max(bottom, 0) > 4) 0.5 + 0.4 * chance.of(20) else 0.0
    val eaves = Math.max(house.eaves - parapet, bottom + 0.3)

    val ofOthers = points.indices.map(i => neighbours.coverOf(number, points(i), points(nextOf(i)), isOwn = false))
    val ofOwn = points.indices.map(i => neighbours.coverOf(number, points(i), points(nextOf(i)), isOwn = true))
    def isShared(i: Int): Boolean = Math.max(ofOthers(i), ofOwn(i)) > foot + eaves - 2.5

    val fall = if (points.length == 4 && house.isFallGuessed) fallBetween(points, isShared, house.roofFall) else house.roofFall
    val overhang = if (!isNear || house.kind == BuildingKind.Greenhouse) 0.0 else if (look.style == HouseStyle.OldPlaster || look.style == HouseStyle.Palace) 0.45 else if (house.kind == BuildingKind.Shed) 0.15 else 0.35
    // in a row the ridge goes on from house to house, round the corner too
    val isOfRow = house.roof == RoofShape.Gabled && points.length != 4 && house.isRoofGuessed && points.indices.count(isShared) >= 2
    val body = HouseBody.of(shape, HouseRoof(if (isFlat) RoofShape.Flat else if (isOfRow) RoofShape.Hipped else house.roof, house.roofHeight, fall, overhang, parapet), bottom, eaves, isShared, hasFloor = hangs && isNear)

    val isTowerOfChurch = look.style == HouseStyle.Church && (house.shape.area < 170 && house.eaves > 18 || house.shape.area < 60)
    val style = if (isTowerOfChurch) HouseStyle.Belfry else look.style
    val bay = if (style.trim > 0) style.bay * chance.between(40, 0.86, 1.22) else style.bay
    val layout = new WallLayout(shape, bay)
    val base = if (hangs) house.minHeight else 0.0
    val top = eaves + parapet
    // a wall without windows shows the stones or the bricks of the rest
    val ofBlank = if (HouseMaker.shown.contains(style.stuff)) style else HouseStyle.Blank
    val blank = HouseCode(if (look.isTold || ofBlank == style) look.wall else look.wall * 0.85, chance.number, ofBlank.ordinal, bay = 1)
    val roofCode = HouseCode.of(look.roof, look.roofColor, chance.number)

    val balconies = new Balconies(mesh, chance, look.wall)

    for (face <- body.faces) face.side match {
      case HouseSide.Wall =>
        val i = face.edge
        val (others, own) = (ofOthers(i) - foot, ofOwn(i) - foot)
        val covered = Math.max(others, own)
        if (covered < face.corners(2).y - 0.05 || covered < face.corners(3).y - 0.05) {
          val lifted = if (covered > bottom + 1) liftedTo(face, covered - 0.4) else face
          if (lifted != null) {
            // a party wall that shows over a lower neighbour has no windows, a tower beside a low house has
            val isBlank = others > base + 2 && top - others < 9 || layout.bay(i) == 0 || style == HouseStyle.Blank
            if (isBlank) mesh.add(lifted, foot, blank)(alongWall(face, 0, 1, 0)) else {
              val ofFoot = footOf(house, style, chance, isOverOthers = hangs || covered > base + 2, points(i), points(nextOf(i)))
              val code = codeOf(house, look.wall, style, chance, layout.bay(i), top - base, ofFoot)
              mesh.add(lifted, foot, code)(alongWall(face, layout.from(i), layout.bay(i), base))
              if (isNear && style.balconies > 0 && code.floors >= 3) {
                val (from, to) = (points(i), points(nextOf(i)))
                balconies.add(Pga3dPoint(from.x, foot + base, from.z), Pga3dPoint(to.x, foot + base, to.z), layout.from(i), code, least = Math.max(covered - base, 2), style.balconies)
              }
            }
          }
        }
      case HouseSide.Gable | HouseSide.Roof if isSlantingWall(face, house, base) && style.wide > HouseStyle.Belfry.wide => slantingWall(face, house, look.wall, style, chance, foot, base)
      case HouseSide.Gable => gable(face, foot, eaves, if (style == HouseStyle.Blank || face.edge < 0 || ofOthers(face.edge) > foot + eaves - 2.5) null else style, look.wall, blank, chance)
      case HouseSide.Roof =>
        val axes = new FaceAxes(face.normal)
        val origin = face.corners(0)
        if (face.normal.y > 0.999) mesh.add(face, foot, roofCode) { corner =>
          val off = GroundPoint(corner.x - origin.x, corner.z - origin.z)
          Uv(off.x * fall.right.x + off.z * fall.right.z, off.x * fall.x + off.z * fall.z)
        } else mesh.add(face, foot, roofCode)(corner => Uv(axes.along(corner - origin), axes.up(corner - origin)))
      case HouseSide.Parapet => mesh.add(face, foot, blank)(alongWall(face, 0, 1, 0))
      case HouseSide.Coping => mesh.add(face, foot, HouseCode.of(RoofStuff.Concrete, HouseMaker.coping, chance.number))(corner => Uv(corner.x, corner.z))
      case HouseSide.Eaves => mesh.add(face, foot, HouseCode.of(RoofStuff.Paint, HouseMaker.wood, chance.number))(corner => Uv(corner.x, corner.z))
      case HouseSide.Floor => mesh.add(face, foot, HouseCode.of(RoofStuff.Concrete, HouseMaker.coping, chance.number))(corner => Uv(corner.x, corner.z))
    }
    if (MonumentMaker.isFor(told)) new MonumentMaker(mesh, told, foot, look.wall).add()
    else if (detail != CellDetail.Far) new RoofThings(mesh, house, look, body, foot, (at, y) => neighbours.isFree(number, at, y + foot)).add(isWhole = isNear, hasTanks = looks.isOfTowers)
  }

  /** The ridge of a house in a row goes from neighbour to neighbour. */
  private def fallBetween(points: ArraySeq[GroundPoint], isShared: Int => Boolean, usual: GroundPoint): GroundPoint = {
    val (first, second) = (isShared(0) && isShared(2), isShared(1) && isShared(3))
    if (first == second) usual else {
      val along = if (first) points(1) - points(0) else points(2) - points(1)
      along * (1 / Math.max(along.length, 1e-6))
    }
  }

  /** a roof as high as a house is a wall of its tower */
  private def isSlantingWall(face: HouseFace, house: Building, base: Double): Boolean =
    house.roofHeight > 25 && face.normal.y < 0.3 && (0 until face.corners.size).map(face.corners(_).y).min < base + 0.7 * (house.height - base)

  private def slantingWall(face: HouseFace, house: Building, color: LinearColor, style: HouseStyle, chance: HouseChance, foot: Double, base: Double): Unit = {
    val axes = new FaceAxes(face.normal)
    def along(corner: Pga3dPoint): Double = axes.along(corner - face.corners(0))
    val alongs = ArraySeq.tabulate(face.corners.size)(i => along(face.corners(i)))
    val bay = (alongs.max - alongs.min) / Math.max(1, Math.round((alongs.max - alongs.min) / style.bay))
    val code = codeOf(house, color, style, chance, bay, house.height - base, if (base > 0) FloorKind.Upper else FloorKind.Doors)
    mesh.add(face, foot, code)(corner => Uv((along(corner) - alongs.min) / bay, corner.y - base))
  }

  /** the part of a wall over a height, null if there is none */
  private def liftedTo(face: HouseFace, y: Double): HouseFace | Null = {
    val corners = ArraySeq.tabulate(face.corners.size)(face.corners(_))
    HouseFace.of(face.side, face.edge, corners.map(corner => if (corner.y < y) Pga3dPoint(corner.x, y, corner.z) else corner)*)
  }

  /** @param from bays where the wall begins */
  private def alongWall(face: HouseFace, from: Double, bay: Double, base: Double)(corner: Pga3dPoint): Uv = {
    val start = face.corners(0)
    Uv(from + Math.hypot(corner.x - start.x, corner.z - start.z) / bay, corner.y - base)
  }

  private def codeOf(house: Building, color: LinearColor, style: HouseStyle, chance: HouseChance, bay: Double, height: Double, foot: FloorKind): HouseCode = {
    if (style == HouseStyle.Church) {
      val floors = Math.max(1, Math.ceil((height - 0.4) / HouseCode.mostStorey).toInt)
      return HouseCode(color, chance.number, style.ordinal, FloorKind.Upper, bay, HouseCode.storeyWithin((height - 0.4) / floors), floors)
    }
    val room = height - style.cornice - 0.1
    def storeyOf(floors: Int): Double = room / (floors - 1 + foot.height)

    val told = Math.max(house.levels, 1)
    val floors = {
      if (storeyOf(told) >= 2.45 && storeyOf(told) <= 5.4) told
      else Math.max(1, Math.round(room / house.kind.levelHeight + 1 - foot.height).toInt)
    }
    // a wall lower than a door has nothing
    if (floors > 127) return HouseCode(color, chance.number, style.ordinal, foot, bay, HouseCode.storeyWithin(room / 126), 126)
    if (storeyOf(floors) < 2.2) HouseCode(color, chance.number, style.ordinal, FloorKind.Upper, bay, 3, 0)
    else HouseCode(color, chance.number, style.ordinal, foot, bay, HouseCode.storeyWithin(storeyOf(floors)), floors)
  }

  private def footOf(house: Building, style: HouseStyle, chance: HouseChance, isOverOthers: Boolean, from: GroundPoint, to: GroundPoint): FloorKind = {
    if (isOverOthers || style == HouseStyle.Fortress || style == HouseStyle.Belfry || style == HouseStyle.Greenhouse) return FloorKind.Upper
    val street = neighbours.streetBefore(from, to)
    if (street == null) return if (style == HouseStyle.Hall && chance.of(30) < 0.5) FloorKind.Doors else FloorKind.Plain
    val hasShops = house.kind match {
      case BuildingKind.Commercial => 0.85
      case BuildingKind.Apartments => street.kind match {
        case StreetKind.Pedestrian | StreetKind.LivingStreet => 0.7
        case StreetKind.Primary | StreetKind.Secondary | StreetKind.Tertiary => 0.6
        case StreetKind.Residential => if (looks.isDense) 0.35 else 0.04
        case _ => 0.05
      }
      case _ => 0.0
    }
    if (style != HouseStyle.Hall && style != HouseStyle.Panels && chance.of(31) < hasShops) FloorKind.Shops else FloorKind.Doors
  }

  /** @param style null for a wall without windows */
  private def gable(face: HouseFace, foot: Double, eaves: Double, style: HouseStyle | Null, color: LinearColor, blank: HouseCode, chance: HouseChance): Unit = {
    val (from, to) = (face.corners(0), face.corners(1))
    val width = Math.hypot(to.x - from.x, to.z - from.z)
    val rise = (0 until face.corners.size).map(face.corners(_).y).max - eaves
    if (style == null || width < 5 || rise < 2.2) mesh.add(face, foot, blank)(alongWall(face, 0, 1, 0)) else {
      val storey = HouseCode.leastStorey + rise / HouseMaker.gableStep * HouseCode.storeyStep
      val code = HouseCode(color, chance.number, style.ordinal, FloorKind.Upper, bay = Math.min(style.bay, 3.2), storey, floors = Math.round(width / 2 / 3.2 * 4).toInt)
      mesh.add(face, foot, code) { corner =>
        val along = ((corner.x - from.x) * (to.x - from.x) + (corner.z - from.z) * (to.z - from.z)) / width
        Uv(HouseMaker.gableFrom + 0.5 + (along - width / 2) / Math.min(style.bay, 3.2), corner.y - eaves)
      }
    }
  }
}


object HouseMaker {
  /** Of a gable u goes from here at its middle, so the shader knows it; what tells the storey of a wall tells its height, in steps of so many metres. */
  val gableFrom = 1024.0
  val gableStep = 0.5

  private val shown = Set(WallStuff.Brick, WallStuff.Ashlar, WallStuff.Rubble, WallStuff.Boards)
  private val coping = LinearColor(0.30, 0.29, 0.27)
  private val wood = LinearColor(0.16, 0.12, 0.085)
}
