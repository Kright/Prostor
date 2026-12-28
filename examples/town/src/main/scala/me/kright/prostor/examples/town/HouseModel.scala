package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{LinearColor, Uv}

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Makes the faces of houses, a [[House]] at a time. */
final class HouseModel(house: House, to: TownSurfaces) {
  private val look = house.look
  private val random = new Random(house.seed)
  private val mason = new Mason(to, random)
  private val plaster = Coat(look.wall, Finish.Plaster)
  private val trim = Coat(look.trim, Finish.Stone)
  private val ground = Coat(if (look.hasJoints) mixed(look.wall, look.trim, 0.45) else look.wall, if (look.hasJoints) Finish.Ashlar else Finish.Plaster)
  private val paint = Coat(HouseLook.paint(random), Finish.Paint)
  private val eaves = look.height

  def build(): Unit = {
    for (front <- house.fronts) {
      val isCorner = house.corner != null && front == house.corner
      levels(front, isCorner)
      roof(front, isCorner)
      if (!isCorner) yard(front)
    }
    val corner = house.corner
    if (corner != null && look.floors >= 2 && random.nextInt(3) < 2) tower(corner)
  }

  private def levels(wall: Wall, isCorner: Boolean): Unit = {
    val count = Math.max(1, Math.round(wall.length / look.bay).toInt)
    val bay = wall.length / count
    if (look.hasShops) shop(wall, count, bay) else entrance(wall, count, bay)

    for (floor <- 0 until look.floors; i <- 0 until count) {
      val y = look.ground + floor * look.storey
      val isLast = floor == look.floors - 1
      val top = y + look.storey + (if (isLast) 0.5 else 0)
      val height = look.storey - (if (isLast && look.floors > 1) 1.65 else 1.35)
      window(wall, plaster, i * bay, y, (i + 1) * bay, top, floor)(centered((i + 0.5) * bay, Math.min(1.15, 0.42 * bay), y + 0.85, height))
    }

    to.facade.moulding(trim, wall)((0, look.ground - 0.12), (0.12, look.ground - 0.06), (0.12, look.ground + 0.08), (0, look.ground + 0.14))
    to.facade.moulding(trim, wall)((0, eaves - 0.55), (0.1, eaves - 0.5), (0.1, eaves - 0.32), (0.34, eaves - 0.14), (0.38, eaves), (0, eaves + 0.03))
    to.facade.moulding(Coat(HouseModel.foot, Finish.Stone), wall)((0.05, 0), (0.05, 0.5), (0, 0.55))
  }

  private def centered(middle: Double, width: Double, y: Double, height: Double): Opening =
    Opening(middle - width / 2, middle + width / 2, y, y + height, rise = if (look.heads == WindowHead.Arch) 0.16 * width else 0)

  /** a part of the wall with a window in it, and what is around that */
  private def window(wall: Wall, coat: Coat, u: Double, y: Double, toU: Double, toY: Double, floor: Int)(opening: Opening): Unit = {
    val facade = to.facade
    mason.hole(wall, coat, trim, u, y, toU, toY, opening, WindowUse.Room, depth = 0.2)
    mason.frame(wall, opening, trim, width = 0.13)
    facade.box(trim, wall, opening.u - 0.2, opening.toU + 0.2, opening.y - 0.12, opening.y, 0, 0.14)
    val (left, right, top) = (opening.u - 0.18, opening.toU + 0.18, opening.toY + 0.13)
    look.heads match {
      case WindowHead.Pediment if floor == 0 =>
        facade.box(trim, wall, left, right, top, top + 0.12, 0, 0.16)
        val (from, to_, peak) = (left - 0.02, right + 0.02, top + 0.5)
        facade.face(trim, wall.at(from, top + 0.12, 0.14), wall.at(to_, top + 0.12, 0.14), wall.at(opening.middle, peak, 0.14))
        facade.face(trim, wall.at(to_, top + 0.12, 0.14), wall.at(to_, top + 0.12, 0), wall.at(opening.middle, peak, 0), wall.at(opening.middle, peak, 0.14))
        facade.face(trim, wall.at(from, top + 0.12, 0), wall.at(from, top + 0.12, 0.14), wall.at(opening.middle, peak, 0.14), wall.at(opening.middle, peak, 0))
      case WindowHead.Ledge | WindowHead.Pediment => facade.box(trim, wall, left, right, top + 0.04, top + 0.17, 0, 0.18)
      case _ => ()
    }
    val shutters = look.shutters
    if (shutters != null) {
      val leaf = (opening.toU - opening.u) / 2
      for (from <- Seq(opening.u - 0.14 - leaf, opening.toU + 0.14)) facade.box(Coat(shutters, Finish.Slats), wall, from, from + leaf, opening.y - 0.02, opening.toY, 0.02, 0.07)
    }
    if (look.hasFlowers && random.nextInt(3) > 0) {
      facade.box(Coat(LinearColor(0.2, 0.09, 0.05), Finish.Paint), wall, opening.u + 0.02, opening.toU - 0.02, opening.y, opening.y + 0.16, 0.0, 0.2)
      facade.box(Coat(if (house.seed % 2 == 0) HouseModel.geranium else HouseModel.petunia, Finish.Flowers), wall, opening.u, opening.toU, opening.y + 0.15, opening.y + 0.38, -0.05, 0.27)
    }
  }

  private def entrance(wall: Wall, count: Int, bay: Double): Unit = {
    val door = count / 2
    for (i <- 0 until count; (u, toU) = (i * bay, (i + 1) * bay)) {
      if (i == door && wall == house.fronts.head) doorway(wall, u, toU, wide = if (look.floors > 2) 2.2 else 1.25)
      else window(wall, ground, u, 0, toU, look.ground, floor = -1)(centered((i + 0.5) * bay, Math.min(1.15, 0.42 * bay), 1.2, look.ground - 2.05))
    }
  }

  private def doorway(wall: Wall, u: Double, toU: Double, wide: Double): Unit = {
    val width = Math.min(wide, toU - u - 0.7)
    val middle = (u + toU) / 2
    val opening = Opening(middle - width / 2, middle + width / 2, 0, Math.min(2.5 + width / 2, look.ground - 0.4), rise = width / 2)
    val lintel = opening.toY - opening.rise
    mason.around(wall, ground, u, 0, toU, look.ground, opening)
    mason.sides(wall, trim, opening, depth = 0.35)
    mason.frame(wall, opening, trim, width = 0.22)
    mason.pane(wall, opening.copy(y = lintel), WindowUse.Hall, out = -0.34)
    val facade = to.facade
    facade.face(paint, wall.at(opening.u, 0, -0.3), wall.at(opening.toU, 0, -0.3), wall.at(opening.toU, lintel, -0.3), wall.at(opening.u, lintel, -0.3))
    facade.box(paint, wall, opening.u, opening.toU, lintel - 0.08, lintel + 0.06, -0.34, -0.22)
    // two leaves with panels
    for (leaf <- 0 until 2; row <- 0 until 3) {
      val (from, wideOfLeaf) = (opening.u + leaf * width / 2, width / 2)
      facade.box(paint, wall, from + 0.1, from + wideOfLeaf - 0.06, 0.15 + row * (lintel - 0.2) / 3, 0.05 + (row + 1) * (lintel - 0.2) / 3, -0.3, -0.265)
    }
  }

  private def shop(wall: Wall, count: Int, bay: Double): Unit = {
    val facade = to.facade
    val (sill, top) = (0.55, look.ground - 0.95)
    val door = if (count == 1) -1 else count / 2
    val room = ShopSigns.shops(house.shop).trade.room(house.seed)
    for (i <- 0 until count; (u, toU) = (i * bay, (i + 1) * bay)) {
      val opening = if (i == door) Opening((i + 0.5) * bay - 0.55, (i + 0.5) * bay + 0.55, 0.12, top) else Opening(u + 0.28, toU - 0.28, sill, top)
      mason.hole(wall, paint, trim, u, 0, toU, look.ground, opening, WindowUse.Shop, depth = 0.22, room)
      mason.frame(wall, opening, paint, width = 0.09)
    }
    // the board with the name, and a cloth over the windows
    val (from, toU) = (0.25, wall.length - 0.25)
    facade.box(paint, wall, from, toU, top + 0.18, look.ground - 0.16, 0, 0.1)
    val board = Math.min(wall.length - 0.9, 5.2)
    val height = Math.min(0.5, board / ShopSigns.shape)
    val (left, low) = ((wall.length - height * ShopSigns.shape) / 2, (top + look.ground) / 2 - height / 2)
    val row = house.shop
    val rows = ShopSigns.shops.size.toDouble
    to.signs.picture(LinearColor.white, 1, Seq(Uv(0, (row + 1) / rows), Uv(1, (row + 1) / rows), Uv(1, row / rows), Uv(0, row / rows)),
      wall.at(left, low, 0.115), wall.at(left + height * ShopSigns.shape, low, 0.115), wall.at(left + height * ShopSigns.shape, low + height, 0.115), wall.at(left, low + height, 0.115))
    if (house.seed % 3 != 0) awning(wall, from, toU, y = top + 0.2)
  }

  private def awning(wall: Wall, u: Double, toU: Double, y: Double): Unit = {
    val (low, out) = (y - 0.55, 1.25)
    val stripes = 2 * Math.round((toU - u) / 0.7).toInt + 1
    for (i <- 0 until stripes; (a, b) = (u + i * (toU - u) / stripes, u + (i + 1) * (toU - u) / stripes)) {
      val cloth = Coat(if (i % 2 == 0) paint.color else HouseModel.linen, Finish.Paint)
      to.cloth.face(cloth, wall.at(a, low, out), wall.at(b, low, out), wall.at(b, y, 0.05), wall.at(a, y, 0.05))
      to.cloth.face(cloth, wall.at(a, low - 0.2, out), wall.at(b, low - 0.2, out), wall.at(b, low, out), wall.at(a, low, out))
    }
  }

  /** what is seen from above alone */
  private def yard(front: Wall): Unit = {
    val back = new Wall(front.at(front.end(-Wall.depth), 0, -Wall.depth), front.at(front.start(-Wall.depth), 0, -Wall.depth))
    if (front.end(-Wall.depth) - front.start(-Wall.depth) < 1) return

    to.facade.face(plaster, back.at(0, 0), back.at(back.length, 0), back.at(back.length, eaves), back.at(0, eaves))
    val count = (back.length / 3.2).toInt
    for (floor <- 0 to look.floors; i <- 0 until count) {
      val middle = (i + 0.5) * back.length / count
      val y = if (floor == 0) 1.2 else look.ground + (floor - 1) * look.storey + 0.9
      mason.pane(back, Opening(middle - 0.55, middle + 0.55, y, y + 1.5), WindowUse.Room, out = 0.03)
    }
  }

  private def roof(wall: Wall, isCorner: Boolean): Unit = look.roof match {
    case RoofKind.Gable | RoofKind.SteppedGable => gable(wall)
    case kind =>
      val tiles = Coat(look.tiles, Finish.Plaster)
      val steep = 0.82 + 0.02 * (house.seed & 7)
      val slope = {
        if (kind == RoofKind.Mansard) ArraySeq((0.3, eaves), (-0.9, eaves + 2.7), (-Wall.ridge, eaves + 3.9))
        else ArraySeq((0.42, eaves - 0.02), (-Wall.ridge, eaves + steep * Wall.ridge))
      }
      val back = ArraySeq((-Wall.ridge, slope.last._2), (-Wall.depth - 0.3, eaves - 0.1))

      def lay(from: (Double, Double), to_ : (Double, Double)): Unit = {
        val ((out, y), (toOut, toY)) = (from, to_)
        val corners = Seq(wall.at(wall.start(out), y, out), wall.at(wall.end(out), y, out), wall.at(wall.end(toOut), toY, toOut), wall.at(wall.start(toOut), toY, toOut))
        if (wall.end(toOut) - wall.start(toOut) > 0.02) to.roofs.face(tiles, corners*)
        else to.roofs.face(tiles, corners.take(3)*)
      }

      for ((from, next) <- slope.zip(slope.tail)) lay(from, next)
      if (isCorner) return

      lay(back(0), back(1))
      // over a lower neighbour the side of the house is seen
      val section = (0.0, 0.0) +: (0.0, eaves) +: slope.tail :+ (-Wall.depth, eaves) :+ (-Wall.depth, 0.0)
      if (isOpen(wall.left)) to.facade.face(plaster, section.map((out, y) => wall.at(wall.start(out), y, out))*)
      if (isOpen(wall.right)) to.facade.face(plaster, section.reverse.map((out, y) => wall.at(wall.end(out), y, out))*)
      dormers(wall, kind, steep)
      for (_ <- 0 to random.nextInt(2)) chimney(wall, u = random.between(1.0, Math.max(1.1, wall.length - 1)), top = slope.last._2 + 1)
  }

  /** whether another house begins there */
  private def isOpen(end: WallEnd): Boolean = end.lean == end.behind

  private def dormers(wall: Wall, kind: RoofKind, steep: Double): Unit = {
    val count = Math.round(wall.length / look.bay).toInt
    if (kind == RoofKind.Mansard) for (i <- 0 until count) dormer(wall, (i + 0.5) * wall.length / count, out = -0.02, y = eaves + 0.55, depth = 1.3)
    else if (house.seed % 3 != 0) for (i <- 0 until count / 2) dormer(wall, (i + 0.5) * wall.length / (count / 2), out = -1.1, y = eaves + 1.1 * steep + 0.1, depth = 2.4)
  }

  private def dormer(wall: Wall, middle: Double, out: Double, y: Double, depth: Double): Unit = {
    val (half, height) = (0.68, 1.45)
    val (left, right, top, peak, back) = (middle - half, middle + half, y + height, y + height + 0.5, out - depth)
    val opening = Opening(middle - 0.45, middle + 0.45, y + 0.15, top - 0.12)
    mason.around(new Wall(wall.at(0, 0, out), wall.at(wall.length, 0, out)), trim, left, y - 0.6, right, top, opening)
    mason.pane(wall, opening, WindowUse.Room, out = out - 0.05)
    val facade = to.facade
    facade.face(trim, wall.at(left, top, out), wall.at(right, top, out), wall.at(middle, peak, out))
    facade.face(plaster, wall.at(left, y - 0.6, back), wall.at(left, y - 0.6, out), wall.at(left, top, out), wall.at(left, top, back))
    facade.face(plaster, wall.at(right, y - 0.6, out), wall.at(right, y - 0.6, back), wall.at(right, top, back), wall.at(right, top, out))
    val tiles = Coat(look.tiles, Finish.Plaster)
    val (low, wide, front) = (top - 0.1, half + 0.14, out + 0.16)
    to.roofs.face(tiles, wall.at(middle - wide, low, front), wall.at(middle, peak, front), wall.at(middle, peak, back), wall.at(middle - wide, low, back))
    to.roofs.face(tiles, wall.at(middle, peak, front), wall.at(middle + wide, low, front), wall.at(middle + wide, low, back), wall.at(middle, peak, back))
  }

  private def chimney(wall: Wall, u: Double, top: Double): Unit = {
    val brick = Coat(LinearColor(0.32, 0.17, 0.11), Finish.Brick)
    val out = -Wall.ridge + 0.4
    val back = new Wall(wall.at(wall.length, 0), wall.at(0, 0))
    to.facade.box(brick, wall, u, u + 1.1, eaves + 1, top, out - 0.6, out)
    // the side that looks to the yard
    to.facade.face(brick, back.at(back.length - u - 1.1, eaves + 1, 0.6 - out), back.at(back.length - u, eaves + 1, 0.6 - out), back.at(back.length - u, top, 0.6 - out), back.at(back.length - u - 1.1, top, 0.6 - out))
    for (i <- 0 until 2) to.facade.turned(Coat(LinearColor(0.35, 0.14, 0.07), Finish.Plaster), wall.at(u + 0.3 + 0.5 * i, top, out - 0.3), sides = 8)((0.13, 0), (0.1, 0.4), (0, 0.4))
  }

  /** its ridge goes away from the street, and the front hides it */
  private def gable(wall: Wall): Unit = {
    val half = wall.length / 2
    val rise = Math.min(half * 0.95, 6)
    val top = eaves + rise
    val steps = 5
    val outline: ArraySeq[(Double, Double)] = {
      if (look.roof == RoofKind.Gable) ArraySeq((0.0, eaves), (0.0, eaves + 0.5), (half - 0.5, top + 0.45), (half - 0.5, top + 0.9), (half + 0.5, top + 0.9), (half + 0.5, top + 0.45), (wall.length, eaves + 0.5), (wall.length, eaves))
      else {
        def step(i: Int): Double = eaves + 0.65 + rise * i / steps

        val left = ArraySeq.range(0, steps - 1).flatMap(i => ArraySeq((half * i / steps, step(i)), (half * (i + 1) / steps, step(i))))
        val up = (0.0, eaves) +: left :+ (half * (steps - 1) / steps, step(steps - 1))
        up ++ up.reverse.map((u, y) => (wall.length - u, y))
      }
    }
    val facade = to.facade
    val thick = 0.4
    for (((u, y), (toU, toY)) <- outline.zip(outline.tail) if toU > u) {
      facade.face(plaster, wall.at(u, eaves), wall.at(toU, eaves), wall.at(toU, toY), wall.at(u, y))
      facade.face(plaster, wall.at(toU, eaves, -thick), wall.at(u, eaves, -thick), wall.at(u, y, -thick), wall.at(toU, toY, -thick))
    }
    for (((u, y), (toU, toY)) <- outline.zip(outline.tail)) facade.face(trim, wall.at(u, y, 0.06), wall.at(toU, toY, 0.06), wall.at(toU, toY, -thick), wall.at(u, y, -thick))
    val opening = Opening(half - 0.5, half + 0.5, eaves + 0.7, eaves + 2.1, rise = 0.25)
    mason.frame(wall, opening, trim, width = 0.13)
    mason.pane(wall, opening, WindowUse.Room, out = 0.02)

    val tiles = Coat(look.tiles, Finish.Plaster)
    val back = -Wall.depth - 0.2
    to.roofs.face(tiles, wall.at(0, eaves, back), wall.at(0, eaves, -0.2), wall.at(half, top, -0.2), wall.at(half, top, back))
    to.roofs.face(tiles, wall.at(wall.length, eaves, -0.2), wall.at(wall.length, eaves, back), wall.at(half, top, back), wall.at(half, top, -0.2))
    facade.face(plaster, wall.at(wall.length, eaves, -Wall.depth), wall.at(0, eaves, -Wall.depth), wall.at(half, top, -Wall.depth))
    for ((u, isLeft) <- Seq((0.0, true), (wall.length, false))) {
      val side = Seq(wall.at(u, 0, -Wall.depth), wall.at(u, 0), wall.at(u, eaves), wall.at(u, eaves, -Wall.depth))
      facade.face(plaster, (if (isLeft) side else side.reverse)*)
    }
  }

  /** an oriel at a corner, from the first floor to a spire over the eaves */
  private def tower(corner: Wall): Unit = {
    val (sides, radius) = (8, 1.75)
    val foot = corner.at(corner.length / 2, 0, -0.2)
    val top = eaves + 1.3

    def at(i: Int): Pga3dPoint = {
      val angle = 2 * Math.PI * (i + 0.5) / sides
      foot + corner.along * (radius * Math.sin(angle)) + corner.outwards * (radius * Math.cos(angle))
    }

    val facade = to.facade
    for (i <- 0 until sides; wall = new Wall(at(i), at(i + 1))) {
      for (floor <- 0 until look.floors) {
        val y = look.ground + floor * look.storey
        window(wall, plaster, 0, y, wall.length, if (floor == look.floors - 1) top else y + look.storey, floor = 1)(centered(wall.length / 2, 0.72, y + 0.85, look.storey - 1.35))
      }
    }
    facade.turned(trim, foot, sides = 16)((0.3, look.ground - 1.5), (0.7, look.ground - 1.1), (1.4, look.ground - 0.4), (radius + 0.1, look.ground - 0.15), (radius + 0.1, look.ground + 0.1), (radius - 0.1, look.ground + 0.1))
    facade.turned(trim, foot, sides = 16)((radius - 0.1, top - 0.3), (radius + 0.25, top), (radius + 0.25, top + 0.1))
    to.roofs.turned(Coat(HouseModel.copper, Finish.Plaster), foot, sides = 16)(
      (radius + 0.25, top + 0.08), (1.75, top + 0.7), (1.35, top + 1.5), (0.7, top + 2.3), (0.42, top + 3), (0.5, top + 3.4), (0.12, top + 5), (0, top + 6.2))
  }

  private def mixed(a: LinearColor, b: LinearColor, share: Double): LinearColor =
    LinearColor(a.r + (b.r - a.r) * share, a.g + (b.g - a.g) * share, a.b + (b.b - a.b) * share)
}


object HouseModel {
  private val foot = LinearColor(0.3, 0.28, 0.25)
  private val linen = LinearColor(0.75, 0.7, 0.6)
  private val geranium = LinearColor(0.75, 0.05, 0.04)
  private val petunia = LinearColor(0.6, 0.16, 0.42)
  /** green with age */
  val copper = LinearColor(0.16, 0.34, 0.27)
}
