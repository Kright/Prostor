package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.{BridgeDeck, GroundCover, GroundPlan, GroundPoint, RegionGroundKind, StreetSurface}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The ground of a cell as triangles: each piece at its height, a wall wherever one lies lower than the one beside it, and kerbs along the carriageways.
 *
 * @param hasKerbs whether carriageways lie lower than the rest, with stones along them: not to be seen from afar
 * @param decks    that hang over it: where one lies on the ground, this gives way
 * @param deck     whose surface this is, null for the ground itself */
final class CellGround(ground: GroundPlan, hasKerbs: Boolean, decks: ArraySeq[BridgeDeck], deck: BridgeDeck | Null) {
  private val pieces = ground.pieces
  private val heights = ground.cell.heights
  private val middle = GroundPoint(ground.cell.square.middleX, ground.cell.square.middleZ)
  val solid: Sheet = new Sheet(middle.x, middle.z)
  val water: Sheet = new Sheet(middle.x, middle.z)
  /** those of `solid` */
  val floors: SheetFloors = new SheetFloors
  /** those of `water` */
  val waters: SheetFloors = new SheetFloors

  private val count = pieces.points.size
  /** of each point */
  private val lands: Array[Double] = Array.tabulate(count) { i =>
    val at = pieces.points(i)
    if (deck == null) heights.land(at.x, at.z) else deck.height(at.x, at.z)
  }
  private val isAtRoad, isAtWater, isAtPaved = new Array[Boolean](count)
  for (corner <- FastRange(pieces.corners.length)) {
    val (use, point) = (useOf(corner), pieces.corners(corner))
    if (use == RegionGroundKind.Roadway) isAtRoad(point) ||= CellGround.hasKerb(ground.surfaces(pieces.regions(corner / 3)))
    else if (use == RegionGroundKind.Water) isAtWater(point) = true
    if (use.isPaved || use == RegionGroundKind.Yard) isAtPaved(point) = true
  }

  private val vertices = mutable.LongMap.empty[Int]
  addPieces()
  addWalls()
  if (hasKerbs) addKerbs()

  private def useOf(corner: Int): RegionGroundKind = ground.uses(pieces.regions(corner / 3))

  private def coverOf(corner: Int): GroundCover = {
    val region = pieces.regions(corner / 3)
    GroundCover.of(ground.uses(region), ground.surfaces(region))
  }

  /** @param corner of a triangle of the piece that is asked for, `point` one of its vertices */
  def heightOf(point: Int, corner: Int): Double = {
    val (use, over) = (useOf(corner), ground.under(pieces.regions(corner / 3)))
    if (over < 0) heightOf(point, use) else Math.min(heightOf(point, use), decks(over).height(pieces.points(point).x, pieces.points(point).z) - 1.3)
  }

  private def heightOf(point: Int, use: RegionGroundKind): Double = {
    val land = lands(point)
    use match {
      case RegionGroundKind.Water => heights.water(pieces.points(point).x, pieces.points(point).z)
      case RegionGroundKind.Stream => land - 0.35
      case RegionGroundKind.Basin => land - 0.12
      case RegionGroundKind.Roadway => if (hasKerbs && isAtRoad(point)) land - CellGround.kerb else land
      // cars or wheels go over from the carriageway
      case RegionGroundKind.Parking | RegionGroundKind.SharedWay | RegionGroundKind.Path | RegionGroundKind.Cycleway | RegionGroundKind.TrackBed if hasKerbs && isAtRoad(point) => land - CellGround.kerb
      case _ =>
        if (isAtWater(point) && !isAtPaved(point)) heights.water(pieces.points(point).x, pieces.points(point).z) + 0.12
        else land
    }
  }

  private def addPieces(): Unit =
    for (triangle <- FastRange(pieces.triangles)) {
      val first = 3 * triangle
      val (use, isWet) = (useOf(first), isWater(useOf(first)))
      if (use != RegionGroundKind.Open) {
        val sheet = if (isWet) water else solid
        sheet.triangle(vertexOf(first), vertexOf(first + 1), vertexOf(first + 2))
        (if (isWet) waters else floors).add(sheet.triangles - 1, use)
      }
    }

  private def isWater(use: RegionGroundKind): Boolean = use == RegionGroundKind.Water || use == RegionGroundKind.Stream || use == RegionGroundKind.Basin

  private def vertexOf(corner: Int): Int = {
    val (point, use, cover) = (pieces.corners(corner), useOf(corner), coverOf(corner))
    val under = ground.under(pieces.regions(corner / 3)) + 1
    vertices.getOrElseUpdate(((point.toLong * (decks.length + 1) + under) * RegionGroundKind.values.length + use.ordinal) * GroundCover.values.length + cover.ordinal, {
      val at = pieces.points(point)
      val y = heightOf(point, corner)
      if (isWater(use)) water.vertex(at.x, y, at.z, CellGround.up, 0, 0, LinearColor.white)
      else solid.vertex(at.x, y, at.z, if (deck == null) heights.bedNormal(at.x, at.z) else CellGround.up, cover.ordinal, ground.built.at(at.x, at.z), LinearColor.white)
    })
  }

  private def addWalls(): Unit =
    for (corner <- FastRange(pieces.corners.length)) {
      val beside = pieces.across(corner)
      if (beside >= 0 && pieces.regions(beside / 3) != pieces.regions(corner / 3)) {
        val (use, other) = (useOf(corner), useOf(beside))
        val (from, to) = (pieces.corners(corner), pieces.corners(pieces.next(corner)))
        val (fromTop, toTop) = (heightOf(from, corner), heightOf(to, corner))
        val (fromFoot, toFoot) = (heightOf(from, beside), heightOf(to, beside))
        if (use != RegionGroundKind.Open && other != RegionGroundKind.Open) if (fromTop > fromFoot + 0.004 || toTop > toFoot + 0.004) {
          val under = if (isWater(other)) 0.6 else 0
          val cover = if (other == RegionGroundKind.Roadway) GroundCover.Granite else if (other == RegionGroundKind.Stream) GroundCover.Dirt else if (isWater(other)) GroundCover.Ashlar else coverOf(corner)
          val (a, b) = (pieces.points(from), pieces.points(to))
          solid.quad(a.at(Math.min(fromFoot, fromTop) - under), b.at(Math.min(toFoot, toTop) - under), b.at(toTop), a.at(fromTop), cover.ordinal, 0, LinearColor.white)
        }
      }
    }

  /** a stone along each kerb, a finger over the pavement behind it */
  private def addKerbs(): Unit = {
    def isKerb(corner: Int): Boolean = {
      val beside = pieces.across(corner)
      beside >= 0 && useOf(beside) == RegionGroundKind.Roadway && CellGround.hasKerb(ground.surfaces(pieces.regions(beside / 3))) && useOf(corner) != RegionGroundKind.Roadway && useOf(corner) != RegionGroundKind.Open && !isWater(useOf(corner)) && {
        val (from, to, use) = (pieces.corners(corner), pieces.corners(pieces.next(corner)), corner)
        heightOf(from, use) > lands(from) - 0.06 && heightOf(to, use) > lands(to) - 0.06
      }
    }
    val kerbs = new Rim(pieces, ArraySeq.range(0, pieces.corners.length).filter(isKerb))
    for (corner <- kerbs.corners) {
      val (from, to) = (pieces.corners(corner), pieces.corners(pieces.next(corner)))
      val (a, b) = (pieces.points(from), pieces.points(to))
      val (fromInner, toInner) = (kerbs.inner(from, corner, CellGround.stone), kerbs.inner(to, corner, CellGround.stone))
      val (y, toY) = (lands(from) + 0.012, lands(to) + 0.012)
      val top = solid.triangles
      solid.quad(a.at(y), b.at(toY), toInner.at(toY), fromInner.at(y), GroundCover.Granite.ordinal, 0, LinearColor.white)
      for (triangle <- FastRange(top, solid.triangles)) floors.add(triangle, useOf(corner))
      solid.quad(a.at(lands(from) - 0.01), b.at(lands(to) - 0.01), b.at(toY), a.at(y), GroundCover.Granite.ordinal, 0, LinearColor.white)
    }
  }
}


object CellGround {
  /** metres from the carriageway up to all else */
  val kerb: Double = 0.12
  /** metres of a kerb seen from above */
  val stone: Double = 0.22
  val up: Pga3dVector = Pga3dVector(0, 1, 0)

  /** a road of earth, gravel or grass lies as high as what is beside it */
  def hasKerb(road: StreetSurface): Boolean = GroundCover.of(RegionGroundKind.Roadway, road) match {
    case GroundCover.Dirt | GroundCover.Gravel | GroundCover.Sand | GroundCover.Lawn => false
    case _ => true
  }
}
