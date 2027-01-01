package me.kright.prostor.scenery.houses

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Uv}
import me.kright.prostor.region.{Building, GroundPoint, HouseBody, HouseFace, HouseSide}
import me.kright.prostor.scenery.{HouseLook, HouseStyle, RoofStuff}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.boundary
import scala.util.boundary.break

/** What stands on a roof: chimneys, dormers and windows in the slope; on a flat one huts of lifts, coolers, vents and tanks.
 *
 * @param foot metres over the sea
 * @param isFree whether nothing of another house or part is over a place at a height over the foot */
final class RoofThings(mesh: HouseMesh, house: Building, look: HouseLook, body: HouseBody, foot: Double, isFree: (GroundPoint, Double) => Boolean) {
  private val chance = new HouseChance(house.id)
  private var asked = 1000

  private def next(least: Double, most: Double): Double = {
    asked += 1
    chance.between(asked, least, most)
  }

  private def plain(color: LinearColor, stuff: RoofStuff): HouseCode = HouseCode.of(stuff, color, chance.number)

  private def windowless(color: LinearColor, style: HouseStyle): HouseCode = HouseCode(color, chance.number, style.ordinal, bay = 1)

  private def over(point: Pga3dPoint, up: Double = 0): Pga3dPoint = Pga3dPoint(point.x, point.y + foot + up, point.z)

  /** @param isWhole false without what is smaller than a chimney */
  def add(isWhole: Boolean, hasTanks: Boolean): Unit = {
    val roofs = body.faces.filter(face => face.side == HouseSide.Roof && face.normals == null)
    val slopes = roofs.filter(face => face.normal.y > 0.35 && face.normal.y < 0.97 && face.edge >= 0).map(new RoofSlope(_)).filter(slope => slope.width > 2.5 && slope.length > 2)
    if (slopes.nonEmpty && RoofThings.withChimneys.contains(look.style) && house.height < 3.5 * Math.sqrt(house.shape.area)) {
      if (slopes.map(_.length).max > 4) dormers(slopes, isWhole)
      chimneys(slopes, isWhole)
    }
    for (roof <- roofs if roof.normal.y > 0.999 && roof.area > 40 && house.eaves > 3.2) onFlat(roof, isWhole, hasTanks)
  }

  private def chimneys(slopes: ArraySeq[RoofSlope], hasCaps: Boolean): Unit = {
    val brick = windowless(RoofThings.bricks((next(0, 0.999) * RoofThings.bricks.length).toInt), HouseStyle.Brick)
    val count = Math.clamp(Math.round(house.shape.area / 110 + next(-0.4, 0.9)), 1, 6).toInt
    val tall = next(0.5, 1.1)
    for (_ <- 0 until count) boundary {
      for (_ <- 0 until 5) {
        val slope = slopes((next(0, 0.999) * slopes.length).toInt)
        val (u, v) = (next(0.06, 0.94) * slope.width, slope.length * next(0.62, 0.9))
        if (slope.isWithin(u, v, 0.4)) {
          val at = slope.at(u, v)
          val length = next(0.55, 1.5)
          val high = Math.max(slope.highest - at.y, 0) * 0.8 + tall + 0.5
          mesh.box(brick, plain(RoofThings.soot, RoofStuff.Concrete), over(at, -0.5), slope.along, length, 0.5, high)
          if (hasCaps) mesh.box(plain(RoofThings.soot, RoofStuff.Concrete), plain(RoofThings.soot, RoofStuff.Concrete), over(at, high - 0.5), slope.along, length + 0.12, 0.62, 0.1)
          break()
        }
      }
    }
  }

  private def dormers(slopes: ArraySeq[RoofSlope], hasSkylights: Boolean): Unit = {
    val c = next(0, 1)
    val isOfTown = look.style == HouseStyle.OldPlaster || look.style == HouseStyle.Palace || look.style == HouseStyle.Timbered
    // where roofs are of sheets few have them
    val hasDormers = c < (if (!isOfTown) 0.16 else if (look.roof == RoofStuff.Metal) 0.12 else 0.5)
    if (!hasDormers && c > 0.75) return
    val every = next(3.0, 5.4)
    val wide = next(1.15, 1.6)
    val high = next(1.15, 1.5)
    val isGabled = next(0, 1) < 0.6
    val cheeks = plain(if (next(0, 1) < 0.5) look.roofColor else LinearColor(0.2, 0.2, 0.2), RoofStuff.Metal)
    val window = HouseCode(LinearColor(0.5, 0.47, 0.42), chance.number, HouseStyle.Cottage.ordinal, FloorKind.Upper, bay = wide, storey = HouseCode.leastStorey, floors = 1)
    val top = plain(look.roofColor, look.roof)
    for (slope <- slopes if slope.width > 4 && slope.steepness > 0.45 && slope.length * slope.sine > high + 1.6) {
      val count = Math.floor((slope.width - 1.5) / every).toInt
      val v = 0.7 / slope.sine
      val deep = (high + (if (isGabled) 0.45 * wide else 0.25)) / slope.sine
      for (i <- 0 until count) {
        val u = slope.width / 2 + (i - (count - 1) / 2.0) * every
        if (slope.isWithin(u, v, 0.6 * wide) && slope.isWithin(u, v + deep, 0.6 * wide)) {
          if (hasDormers) dormer(slope, u, v, wide, high, isGabled, window, cheeks, top) else if (next(0, 1) < 0.6 && hasSkylights) skylight(slope, u, v + 0.8)
        }
      }
    }
  }

  private def dormer(slope: RoofSlope, u: Double, v: Double, wide: Double, high: Double, isGabled: Boolean, window: HouseCode, cheeks: HouseCode, roof: HouseCode): Unit = {
    val (a, b) = (over(slope.at(u - wide / 2, v)), over(slope.at(u + wide / 2, v)))
    def back(from: Pga3dPoint, height: Double): Pga3dPoint = from + slope.inwards * (height / slope.steepness) + Pga3dVector(0, height, 0)
    val up = Pga3dVector(0, high, 0)
    mesh.face(window, FlatArray(a, b, b + up, a + up), (right, y) => Uv(right / wide, y + 0.72))
    mesh.face(cheeks, a, a + up, back(a, high))
    mesh.face(cheeks, b, back(b, high), b + up)
    val out = slope.inwards * -0.15
    if (isGabled) {
      val rise = 0.45 * wide
      val middle = over(slope.at(u, v))
      val ridge = middle + Pga3dVector(0, high + rise, 0)
      val end = back(middle, high + rise)
      mesh.face(cheeks, a + up, b + up, ridge)
      mesh.face(roof, a + up + out, ridge + out, end, back(a, high))
      mesh.face(roof, ridge + out, b + up + out, back(b, high), end)
    } else {
      val lift = Pga3dVector(0, 0.25, 0)
      val (left, right) = (back(a, high + 0.25), back(b, high + 0.25))
      mesh.face(roof, a + up + out, b + up + out, right, left)
      mesh.face(cheeks, a + up, left, back(a, high))
      mesh.face(cheeks, b + up, back(b, high), right)
    }
  }

  private def skylight(slope: RoofSlope, u: Double, v: Double): Unit = {
    val off = slope.face.normal * 0.06
    def corner(du: Double, dv: Double): Pga3dPoint = over(slope.at(u + du, v + dv)) + off
    mesh.face(plain(RoofStuff.Panes.color, RoofStuff.Panes), corner(-0.4, 0), corner(0.4, 0), corner(0.4, 1.3), corner(-0.4, 1.3))
  }

  private def onFlat(roof: HouseFace, isWhole: Boolean, hasTanks: Boolean): Unit = {
    val slope = new RoofSlope(roof)
    val along = longestWay
    val y = roof.corners(0).y
    val isWork = look.style == HouseStyle.Offices || look.style == HouseStyle.Curtain || look.style == HouseStyle.Piers || look.style == HouseStyle.Hall
    val taken = ArrayBuffer[(at: GroundPoint, size: Double)]()

    /** a free place for a box, null if none is found */
    def place(length: Double, width: Double): GroundPoint | Null = boundary {
      val reach = 0.5 * Math.hypot(length, width)
      for (_ <- 0 until 8) {
        val at = slope.somewhere(next(0, 1), next(0, 1))
        if (taken.forall(one => (one.at - at).length > one.size + reach) && slope.holds(at, along, length + 1.6, width + 1.6) && isFree(at, y + 0.5)) {
          taken += ((at, reach))
          break(at)
        }
      }
      null
    }

    def box(length: Double, width: Double, height: Double, sides: HouseCode, top: HouseCode): Unit = {
      val at = place(length, width)
      if (at != null) mesh.box(sides, top, Pga3dPoint(at.x, foot + y, at.z), along, length, width, height)
    }

    val gravel = plain(RoofStuff.Gravel.color, RoofStuff.Gravel)
    if (house.levels >= 5 && look.style != HouseStyle.Hall) {
      val wall = windowless(look.wall * 0.9, if (look.style == HouseStyle.Curtain) HouseStyle.Offices else look.style)
      for (_ <- 0 until Math.clamp(Math.round(roof.area / 450), 1, 5).toInt) box(next(3.5, 7), next(3, 4.5), next(2.5, 3.6), wall, gravel)
    }
    else if (roof.area > 260 && house.levels >= 2) {
      val head = windowless(look.wall * 0.8, HouseStyle.Blank)
      for (_ <- 0 until Math.clamp(Math.round(roof.area / 900), 1, 12).toInt) box(next(2.6, 4), next(2.4, 3), next(2.2, 2.7), head, gravel)
    }
    if (hasTanks && house.levels >= 6 && house.levels <= 40 && !isWork && next(0, 1) < 0.55) {
      val at = place(4.2, 4.2)
      if (at != null) tank(Pga3dPoint(at.x, foot + y, at.z), along)
    }
    if (isWhole || roof.area > 500) {
      val metal = plain(LinearColor(0.32, 0.33, 0.33), RoofStuff.Metal)
      val pale = plain(LinearColor(0.34, 0.33, 0.31), RoofStuff.Concrete)
      if (look.style == HouseStyle.Hall) for (_ <- 0 until Math.min(roof.area / 180, if (isWhole) 60 else 16).toInt) box(4.5, 1.6, 0.45, pale, plain(LinearColor(0.35, 0.38, 0.38), RoofStuff.Paint))
      // bands of glass over a hall or a shop as large as a block
      if (roof.area > 3000 && house.levels < 9) for (_ <- 0 until Math.min(roof.area / 900, 24).toInt) box(next(12, 26), 2.4, 0.7, pale, plain(RoofStuff.Panes.color, RoofStuff.Panes))
      if (isWork) for (_ <- 0 until Math.min(roof.area / 170, if (isWhole) 40 else 8).toInt) box(next(1.6, 4.2), next(1.4, 2.2), next(1.1, 2.0), metal, metal)
      if (isWhole) for (_ <- 0 until Math.min(roof.area / 70, 40).toInt) {
        val size = next(0.35, 0.8)
        box(size, size, next(0.5, 1.1), pale, metal)
      }
    }
  }

  /** a tank of wood on legs, as over all old houses of New York */
  private def tank(at: Pga3dPoint, along: GroundPoint): Unit = {
    val wood = plain(LinearColor(0.13, 0.085, 0.055), RoofStuff.Paint)
    val steel = plain(LinearColor(0.06, 0.06, 0.06), RoofStuff.Paint)
    val legs = next(2.2, 4)
    for (a <- ArraySeq(-1, 1); b <- ArraySeq(-1, 1)) {
      val off = along * (a * 1.2) + along.right * (b * 1.2)
      mesh.box(steel, steel, at + Pga3dVector(off.x, 0, off.z), along, 0.18, 0.18, legs)
    }
    val sides = 10
    val radius = next(1.6, 2.1)
    val high = radius * 1.9
    def rim(i: Int, y: Double, r: Double): Pga3dPoint = {
      val angle = -2 * Math.PI * i / sides
      Pga3dPoint(at.x + r * Math.cos(angle), at.y + y, at.z + r * Math.sin(angle))
    }
    for (i <- 0 until sides) {
      mesh.face(wood, rim(i, legs, radius), rim(i + 1, legs, radius), rim(i + 1, legs + high, radius), rim(i, legs + high, radius))
      mesh.face(steel, rim(i, legs + high, radius * 1.06), rim(i + 1, legs + high, radius * 1.06), Pga3dPoint(at.x, at.y + legs + high + 1.1, at.z))
    }
    mesh.face(steel, FlatArray.from((0 until sides).map(i => rim(-i, legs, radius))), (u, v) => Uv(u, v))
  }

  private def longestWay: GroundPoint = {
    val outline = body.shape.outline
    val ways = (0 until outline.size).map(i => outline((i + 1) % outline.size) - outline(i))
    val longest = ways.maxBy(_.length)
    longest * (1 / Math.max(longest.length, 1e-6))
  }
}


private object RoofThings {
  private val withChimneys = Set(HouseStyle.Wooden, HouseStyle.OldPlaster, HouseStyle.Palace, HouseStyle.Cottage, HouseStyle.BrickCottage, HouseStyle.Timbered, HouseStyle.Brick)
  private val bricks = ArraySeq(LinearColor(0.26, 0.10, 0.07), LinearColor(0.33, 0.29, 0.24), LinearColor(0.21, 0.09, 0.06), LinearColor(0.42, 0.38, 0.32))
  private val soot = LinearColor(0.20, 0.19, 0.18)
}
