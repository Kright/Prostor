package me.kright.prostor.scenery.houses

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.surface.StandingRow
import me.kright.prostor.region.{GroundPoint, RegionHeights, RegionRow, RowKind, RowMaterial}
import me.kright.prostor.scenery.{CellDetail, HouseStyle, RoofStuff}

/** Walls and fences along lines. Hedges, trees and cliffs are of others.
 *
 * @param tiles  of the roof over the way along the top of the walls of a town; null where they have teeth instead
 * @param isFree whether no house stands at a place: the map often tells a wall both as a line and as a house */
final class RowMaker(mesh: HouseMesh, heights: RegionHeights, detail: CellDetail, tiles: LinearColor | Null, isFree: GroundPoint => Boolean) {
  import RowMaker.*

  def add(standing: StandingRow): Unit = {
    add(standing.row)
    if (detail == CellDetail.Near) {
      val points = standing.row.line.points
      if (standing.isOpenAtStart) end(standing.row, points(0), points(1))
      if (standing.isOpenAtEnd) end(standing.row, points(points.size - 1), points(points.size - 2))
    }
  }

  private def add(row: RegionRow): Unit = if (!row.isOnBridge) row.kind match {
    case RowKind.CityWall => cityWall(row)
    case RowKind.Wall if detail != CellDetail.Far => along(row, 10)((from, to) => mesh.bar(wallOf(row), coping, from, to, width = StandingRow.thickness(RowKind.Wall), low = -0.6, high = row.height))
    case RowKind.RetainingWall if detail != CellDetail.Far => retaining(row)
    case RowKind.Fence if detail == CellDetail.Near => fence(row)
    case RowKind.GuardRail if detail == CellDetail.Near =>
      along(row, 4) { (from, to) =>
        mesh.bar(steel, steel, from, to, width = 0.06, low = 0.45, high = 0.75)
        post(steel, from, 0.7)
      }
    case _ =>
  }

  private def ground(at: GroundPoint): Pga3dPoint = Pga3dPoint(at.x, heights.land(at.x, at.z), at.z)

  /** in pieces that follow the ground */
  private def along(row: RegionRow, longest: Double)(add: (Pga3dPoint, Pga3dPoint) => Unit): Unit = {
    val points = row.line.points
    for (i <- 0 until points.size - 1) {
      val way = points(i + 1) - points(i)
      val pieces = Math.max(1, Math.ceil(way.length / longest).toInt)
      for (k <- 0 until pieces if isFree(points(i) + way * ((k + 0.5) / pieces))) add(ground(points(i) + way * (k.toDouble / pieces)), ground(points(i) + way * ((k + 1.0) / pieces)))
    }
  }

  /** a pillar or a strong post beside a way through; masonry that is thick ends as it is */
  private def end(row: RegionRow, at: GroundPoint, inside: GroundPoint): Unit = {
    val way = (inside - at) * (1 / (inside - at).length)
    def pillar(code: HouseCode, top: HouseCode, wide: Double, high: Double): Unit =
      if (isFree(at + way * 0.1)) mesh.box(code, top, ground(at + way * (wide / 2)) + Pga3dVector(0, -0.6, 0), way, wide, wide, 0.6 + high)

    row.kind match {
      case RowKind.Wall => pillar(wallOf(row), coping, 0.5, row.height + 0.15)
      case RowKind.Fence =>
        val code = fenceOf(row).code
        pillar(code, code, 0.12, Math.min(row.height, 3) + 0.15)
      case RowKind.GuardRail => pillar(steel, steel, 0.1, 0.8)
      case _ =>
    }
  }

  private def post(code: HouseCode, at: Pga3dPoint, height: Double): Unit =
    mesh.box(code, code, at + Pga3dVector(0, -0.2, 0), GroundPoint(1, 0), 0.08, 0.08, height + 0.25)

  private def wallOf(row: RegionRow): HouseCode = {
    val chance = new HouseChance(row.id)
    row.material match {
      case RowMaterial.Brick => HouseCode(brick, chance.number, HouseStyle.Brick.ordinal, bay = 1)
      case RowMaterial.Concrete => HouseCode(grey, chance.number, HouseStyle.Offices.ordinal, bay = 1)
      case RowMaterial.Stone => HouseCode(stone, chance.number, HouseStyle.Fortress.ordinal, bay = 1)
      case _ => if (chance.of(1) < 0.5) HouseCode(stone, chance.number, HouseStyle.Fortress.ordinal, bay = 1) else HouseCode(plaster, chance.number, HouseStyle.Blank.ordinal, bay = 1)
    }
  }

  /** the ground beside it is lower on its right */
  private def retaining(row: RegionRow): Unit = {
    val code = HouseCode(stone, new HouseChance(row.id).number, HouseStyle.Fortress.ordinal, bay = 1)
    along(row, 8) { (from, to) =>
      val way = GroundPoint(to.x - from.x, to.z - from.z)
      val off = way.right * (2.5 / Math.max(way.length, 1e-6))
      def higher(at: Pga3dPoint): Double = Math.max(heights.bed(at.x - off.x, at.z - off.z), at.y)
      def lower(at: Pga3dPoint): Double = Math.min(heights.bed(at.x + off.x, at.z + off.z), at.y)
      val top = Math.max(higher(from) - from.y, higher(to) - to.y) + 0.25
      val drop = Math.max(from.y - lower(from), to.y - lower(to))
      mesh.bar(code, coping, from, to, width = StandingRow.thickness(RowKind.RetainingWall), low = -drop - 0.5, high = Math.max(top, Math.min(row.height - drop, 0.9)))
    }
  }

  private def fenceOf(row: RegionRow): (code: HouseCode, isOfBoards: Boolean) = {
    val chance = new HouseChance(row.id)
    val material = row.material
    val isOfBoards = material == RowMaterial.Boards || material == RowMaterial.Concrete || material == null && chance.of(1) < 0.3
    val code = if (material == RowMaterial.Concrete) HouseCode(grey, chance.number, HouseStyle.Blank.ordinal, bay = 1) else if (isOfBoards || material == RowMaterial.Rails) timber else steel
    (code = code, isOfBoards = isOfBoards)
  }

  private def fence(row: RegionRow): Unit = {
    val (code, isOfBoards) = fenceOf(row)
    val high = Math.min(row.height, 3)
    if (isOfBoards) along(row, 8)((from, to) => mesh.bar(code, code, from, to, width = 0.05, low = 0.05, high = high))
    else along(row, 3) { (from, to) =>
      for (level <- Array(0.35, 0.95)) mesh.bar(code, code, from, to, width = 0.04, low = level * high - 0.03, high = level * high + 0.03, hasEnds = false)
      post(code, from, high)
    }
  }

  private def cityWall(row: RegionRow): Unit = {
    val code = HouseCode(rubble, new HouseChance(row.id).number, HouseStyle.Fortress.ordinal, bay = 1)
    val high = Math.max(row.height, 2.5)
    val isPlain = detail == CellDetail.Far
    mesh.isSight = high > 4
    along(row, if (isPlain) 60 else 12) { (from, to) =>
      mesh.bar(code, coping, from, to, width = StandingRow.thickness(RowKind.CityWall), low = -1.5, high = high, hasEnds = !isPlain)
      if (tiles != null && high > 4) roofOver(from, to, high, plain(tiles, RoofStuff.Tiles)) else if (detail == CellDetail.Near) teeth(code, from, to, high)
    }
    mesh.isSight = false
  }

  private def roofOver(from: Pga3dPoint, to: Pga3dPoint, high: Double, tiles: HouseCode): Unit = {
    val way = GroundPoint(to.x - from.x, to.z - from.z)
    if (way.length < 0.05) return
    val off = way.right * (1 / way.length)
    def at(point: Pga3dPoint, side: Double, y: Double): Pga3dPoint = Pga3dPoint(point.x + off.x * side, point.y + high + y, point.z + off.z * side)

    mesh.face(tiles, at(from, 1.2, 0.05), at(to, 1.2, 0.05), at(to, -0.2, 1.35), at(from, -0.2, 1.35))
    mesh.face(tiles, at(to, -1.6, 0.05), at(from, -1.6, 0.05), at(from, -0.2, 1.35), at(to, -0.2, 1.35))
    mesh.face(timber, at(to, 1.2, 0.05), at(from, 1.2, 0.05), at(from, -1.6, 0.05), at(to, -1.6, 0.05))
    mesh.face(timber, at(from, -1.6, 0.05), at(from, 1.2, 0.05), at(from, -0.2, 1.35))
    mesh.face(timber, at(to, 1.2, 0.05), at(to, -1.6, 0.05), at(to, -0.2, 1.35))
  }

  private def teeth(code: HouseCode, from: Pga3dPoint, to: Pga3dPoint, high: Double): Unit = {
    val way = GroundPoint(to.x - from.x, to.z - from.z)
    val count = Math.floor(way.length / 2.4).toInt
    if (count == 0) return
    val along = way * (1 / way.length)
    for (i <- 0 until count; share = (i + 0.5) / count) {
      val at = from + (to - from) * share + Pga3dVector(along.right.x * 0.45, high, along.right.z * 0.45)
      mesh.box(code, coping, at, along, 1.3, 0.5, 0.9)
    }
  }
}


private object RowMaker {
  private val stone = LinearColor(0.27, 0.24, 0.19)
  private val rubble = LinearColor(0.33, 0.27, 0.19)
  private val plaster = LinearColor(0.42, 0.37, 0.29)
  private val brick = LinearColor(0.25, 0.10, 0.07)
  private val grey = LinearColor(0.33, 0.32, 0.30)

  private def plain(color: LinearColor, stuff: RoofStuff): HouseCode = HouseCode.of(stuff, color, chance = 128)

  private val coping = plain(LinearColor(0.28, 0.265, 0.24), RoofStuff.Concrete)
  private val steel = plain(LinearColor(0.10, 0.105, 0.11), RoofStuff.Paint)
  private val timber = plain(LinearColor(0.13, 0.09, 0.06), RoofStuff.Paint)
}
