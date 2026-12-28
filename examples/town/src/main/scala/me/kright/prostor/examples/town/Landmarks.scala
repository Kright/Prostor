package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Placement, Uv}

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What the long views end with. */
object Landmarks {
  private val flagCloths = ArraySeq(LinearColor(0.42, 0.07, 0.05), LinearColor(0.62, 0.58, 0.48), LinearColor(0.05, 0.16, 0.12), LinearColor(0.55, 0.34, 0.07)).map(Coat(_, Finish.Paint))

  /** three-cornered ones on a string */
  def flags(to: TownSurfaces, from: Pga3dPoint, end: Pga3dPoint): Unit = {
    val count = ((end - from).norm / 0.55).toInt

    def string(i: Double): Pga3dPoint = {
      val t = i / count
      from + (end - from) * t + Pga3dVector(0, -4.0 * 0.9 * t * (1 - t), 0)
    }

    val down = Pga3dVector(0, -0.42, 0)
    for (i <- 0 until count) {
      to.facade.bar(StreetThings.iron, string(i), string(i + 1), 0.015)
      to.cloth.face(flagCloths(i % flagCloths.size), string(i + 0.15), string(i + 0.5) + down, string(i + 0.85))
    }
  }

  private val stone = Coat(LinearColor(0.62, 0.57, 0.47), Finish.Ashlar)
  private val white = Coat(LinearColor(0.80, 0.75, 0.66), Finish.Stone)
  private val yellow = Coat(LinearColor(0.76, 0.56, 0.27), Finish.Plaster)
  private val copper = Coat(HouseModel.copper, Finish.Plaster)
  private val gold = Coat(LinearColor(0.85, 0.56, 0.16), Finish.Paint)

  /** the four walls around a rectangle, the first one looks where the place does
   *
   * @param z, toZ metres ahead of the place */
  private def walls(at: Placement, half: Double, z: Double, toZ: Double): ArraySeq[Wall] = {
    val corners = ArraySeq((-half, toZ), (half, toZ), (half, z), (-half, z)).map((x, z) => at(Pga3dPoint(x, 0, z)))
    ArraySeq.tabulate(4)(i => new Wall(corners(i), corners((i + 1) % 4), WallEnd(1, 1), WallEnd(1, 1)))
  }

  /** a tower with a dome before a nave; the place is at the middle of its front */
  def church(to: TownSurfaces, at: Placement): Unit = {
    val random = new Random(4)
    val mason = new Mason(to, random)
    val facade = to.facade
    val (half, height) = (3.9, 27.0)

    def level(walls: ArraySeq[Wall], y: Double, out: Double = 0.45): Unit =
      for (wall <- walls) facade.moulding(white, wall)((0, y - 0.7), (0.12, y - 0.6), (0.12, y - 0.35), (out, y - 0.1), (out, y + 0.05), (0, y + 0.12))

    def edges(wall: Wall, y: Double, toY: Double): Unit = {
      facade.box(white, wall, 0, 0.8, y, toY, 0, 0.12)
      facade.box(white, wall, wall.length - 0.8, wall.length, y, toY, 0, 0.12)
    }

    val tower = walls(at, half, -2 * half, 0)
    for ((wall, i) <- tower.zipWithIndex) {
      val middle = wall.length / 2
      val levels = ArraySeq(0.0, 9.5, 18.5, height)
      for (k <- 0 until 3; (y, toY) = (levels(k), levels(k + 1))) {
        val opening = {
          if (k == 0 && i == 0) Opening(middle - 1.1, middle + 1.1, 0, 4.6, rise = 1.1)
          else if (k == 2) Opening(middle - 0.95, middle + 0.95, y + 1.4, y + 5.6, rise = 0.95)
          else Opening(middle - 0.6, middle + 0.6, y + 2.6, y + 5.6, rise = 0.6)
        }
        mason.hole(wall, yellow, white, 0, y, wall.length, toY, opening, WindowUse.Church, depth = 0.45)
        mason.frame(wall, opening, white, width = 0.3)
        edges(wall, y, toY - 0.6)
      }
      if (i == 0) {
        facade.box(Coat(LinearColor(0.10, 0.05, 0.025), Finish.Paint), wall, middle - 1.1, middle + 1.1, 0, 3.4, -0.44, -0.3)
        facade.box(white, wall, middle - 1.6, middle + 1.6, 4.95, 5.2, 0, 0.35)
      }
      val clock = 1.25
      to.clocks.picture(LinearColor.white, 1, Seq(Uv(0, 1), Uv(1, 1), Uv(1, 0), Uv(0, 0)),
        wall.at(middle - clock, 15.2 - clock, 0.1), wall.at(middle + clock, 15.2 - clock, 0.1), wall.at(middle + clock, 15.2 + clock, 0.1), wall.at(middle - clock, 15.2 + clock, 0.1))
    }
    for (y <- Seq(9.5, 18.5, height)) level(tower, y)
    val middle = at(Pga3dPoint(0, height, -half))
    to.roofs.turned(copper, middle, sides = 24)((half * 1.45, 0), (4.5, 0.5), (4.4, 1.6), (3.9, 3.2), (2.9, 4.7), (1.8, 5.7), (1.35, 6.2))
    facade.turned(white, middle, sides = 12)((1.3, 6.1), (1.3, 9.3), (1.65, 9.5), (1.65, 9.7))
    to.roofs.turned(copper, middle, sides = 16)((1.65, 9.7), (1.5, 10.4), (0.9, 11.4), (0.45, 12.2), (0.35, 13), (0.12, 16), (0.05, 18))
    facade.turned(gold, middle + Pga3dVector(0, 18, 0), sides = 12)((0.05, 0), (0.35, 0.25), (0.35, 0.45), (0.05, 0.7), (0.05, 2.2), (0, 2.2))

    val (wide, long, eaves, ridge) = (6.6, 26.0, 11.0, 18.5)
    val nave = walls(at, wide, -long, -2.2)
    for ((wall, i) <- nave.zipWithIndex) {
      if (i % 2 == 0) facade.face(yellow, wall.at(0, 0), wall.at(wall.length, 0), wall.at(wall.length, eaves), wall.at(wall.length / 2, ridge), wall.at(0, eaves))
      else {
        val bays = 5
        for (k <- 0 until bays; (u, toU) = (k * wall.length / bays, (k + 1) * wall.length / bays)) {
          val opening = Opening((u + toU) / 2 - 0.75, (u + toU) / 2 + 0.75, 3, 8.6, rise = 0.75)
          mason.hole(wall, yellow, white, u, 0, toU, eaves, opening, WindowUse.Church, depth = 0.4)
          mason.frame(wall, opening, white, width = 0.25)
          facade.box(white, wall, u - 0.35, u + 0.35, 0, eaves - 0.6, 0, 0.18)
        }
      }
      facade.moulding(Coat(LinearColor(0.3, 0.28, 0.25), Finish.Stone), wall)((0.12, 0), (0.12, 0.9), (0, 1))
    }
    level(nave, eaves)
    val tiles = Coat(LinearColor(0.32, 0.09, 0.045), Finish.Plaster)
    val (left, right) = (nave(1), nave(3))
    for (side <- Seq(left, right)) {
      to.roofs.face(tiles, side.at(0, eaves, 0.5), side.at(side.length, eaves, 0.5), side.at(side.length, ridge, -wide), side.at(0, ridge, -wide))
    }
    // the choir
    val end = at(Pga3dPoint(0, 0, -long))
    facade.turned(yellow, end, sides = 16)((5, 0), (5, 9.5))
    facade.turned(white, end, sides = 16)((5, 9), (5.35, 9.4), (5.35, 9.6))
    to.roofs.turned(tiles, end, sides = 16)((5.4, 9.6), (0, 15))
  }

  def churchObstacles(at: Placement): ArraySeq[Obstacle] = ArraySeq(
    Obstacle.box(at * Placement.at(0, 0, -3.9), width = 7.9, length = 7.9, height = 27),
    Obstacle.box(at * Placement.at(0, 0, -14), width = 13.3, length = 24, height = 15),
    Obstacle.post(at * Placement.at(0, 0, -26), radius = 5))

  /** A tower that a street goes through; the place is in the middle of the road.
   *
   * @param width metres of the way */
  def gate(to: TownSurfaces, at: Placement, width: Double): Unit = {
    val mason = new Mason(to, new Random(12))
    val facade = to.facade
    val (half, depth, height) = (width / 2 + gatePier, gateDepth, 15.5)
    val arch = Opening(half - width / 2, half + width / 2, 0, 4 + width / 2, rise = width / 2)
    val around = walls(at, half, -depth / 2, depth / 2)
    for ((wall, i) <- around.zipWithIndex) {
      val low = 8.6
      if (i % 2 == 0) mason.around(wall, stone, 0, 0, wall.length, low, arch)
      else facade.face(stone, wall.at(0, 0), wall.at(wall.length, 0), wall.at(wall.length, low), wall.at(0, low))
      if (i == 0) mason.sides(wall, stone, arch, depth)
      if (i % 2 == 0) mason.frame(wall, arch, white, width = 0.4)
      val count = if (i % 2 == 0) 3 else 2
      for (k <- 0 until count; (u, toU) = (k * wall.length / count, (k + 1) * wall.length / count)) {
        val opening = Opening((u + toU) / 2 - 0.5, (u + toU) / 2 + 0.5, low + 2, low + 4.4, rise = 0.5)
        mason.hole(wall, yellow, white, u, low, toU, height, opening, WindowUse.Room, depth = 0.35)
        mason.frame(wall, opening, white, width = 0.16)
      }
      facade.moulding(white, wall)((0, low - 0.3), (0.2, low - 0.15), (0.2, low + 0.1), (0, low + 0.2))
      facade.moulding(white, wall)((0, height - 0.6), (0.15, height - 0.5), (0.45, height - 0.1), (0.45, height + 0.05), (0, height + 0.1))
    }
    val middle = at(Pga3dPoint(0, height, 0))
    // four slopes to a short ridge, and a small tower on it
    val tiles = Coat(LinearColor(0.36, 0.11, 0.055), Finish.Plaster)
    for ((wall, i) <- around.zipWithIndex) {
      val inwards = if (i % 2 == 0) depth / 2 else half
      val cut = if (i % 2 == 0) half - 0.8 else depth / 2
      val low = Seq(wall.at(-0.45, height, 0.45), wall.at(wall.length + 0.45, height, 0.45))
      if (i % 2 == 0) to.roofs.face(tiles, low :+ wall.at(wall.length - cut, height + 6.5, -inwards) :+ wall.at(cut, height + 6.5, -inwards)*)
      else to.roofs.face(tiles, low :+ wall.at(cut, height + 6.5, -inwards + 0.8)*)
    }
    facade.turned(white, middle, sides = 8)((0.8, 5.8), (0.8, 8), (1, 8.1), (1, 8.2))
    to.roofs.turned(copper, middle, sides = 8)((1, 8.2), (0.7, 9), (0.15, 10.2), (0.05, 12), (0, 12.6))
  }

  private val gatePier = 2.4
  private val gateDepth = 6.5

  def gateObstacles(at: Placement, width: Double): ArraySeq[Obstacle] =
    ArraySeq(-1, 1).map(side => Obstacle.box(at * Placement.at(side * (width + gatePier) / 2, 0, 0), width = gatePier, length = gateDepth, height = 15.5))

  /** a basin with a column of three bowls */
  def fountain(to: TownSurfaces, at: Pga3dPoint): Unit = {
    val pale = Coat(LinearColor(0.55, 0.51, 0.44), Finish.Stone)
    val facade = to.facade
    facade.turned(pale, at, sides = 8)((fountainRadius + 0.75, 0), (fountainRadius + 0.75, 0.14), (fountainRadius + 0.35, 0.14), (fountainRadius + 0.35, 0.28), (fountainRadius, 0.28), (fountainRadius, 0.45),
      (fountainRadius - 0.12, 0.55), (fountainRadius - 0.12, 0.85), (fountainRadius + 0.1, 0.95), (fountainRadius + 0.1, 1.08), (fountainRadius - 0.35, 1.08), (fountainRadius - 0.35, 0.3))
    to.water.turned(Coat(LinearColor.white, Finish.Paint), at, sides = 8)((fountainRadius - 0.3, 0.86), (0, 0.86))
    facade.turned(pale, at, sides = 12)((1.1, 0.3), (0.9, 1.2), (0.42, 1.5), (0.34, 2.4), (0.5, 2.7), (1.5, 3.05), (1.62, 3.2), (1.5, 3.25), (0.3, 3.1), (0.3, 4), (0.42, 4.2), (0.8, 4.4), (0.85, 4.52), (0.25, 4.5),
      (0.25, 5), (0.4, 5.1), (0.4, 5.3), (0, 5.3))
    // whoever it is, of old bronze
    facade.turned(copper, at + Pga3dVector(0, 5.3, 0), sides = 12)((0.36, 0), (0.24, 0.5), (0.2, 0.95), (0.3, 1.35), (0.27, 1.6), (0.09, 1.72), (0.14, 1.85), (0.13, 2.02), (0, 2.12))
    facade.turned(gold, at + Pga3dVector(0, 7.5, 0), sides = 8)((0.02, 0), (0.17, 0.05), (0.02, 0.12))
    for (i <- 0 until 8; angle = Math.PI / 4 * i; (aside, ahead) = (Math.sin(angle), Math.cos(angle))) {
      // water that falls from the larger bowl
      val (from, to_) = (1.62, 2.1)
      val across = Pga3dVector(0.05 * ahead, 0, -0.05 * aside)
      val (high, low) = (at + Pga3dVector(from * aside, 3.18, from * ahead), at + Pga3dVector(to_ * aside, 0.86, to_ * ahead))
      val middle = at + Pga3dVector(1.98 * aside, 2.5, 1.98 * ahead)
      to.water.face(Coat(LinearColor.white, Finish.Stone), low - across, low + across, middle + across, middle - across)
      to.water.face(Coat(LinearColor.white, Finish.Stone), middle - across, middle + across, high + across, high - across)
    }
  }

  val fountainRadius = 3.0
}
