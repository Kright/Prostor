package me.kright.prostor.scenery.houses

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.{Building, BuildingKind, BuildingRole, RoofShape}
import me.kright.prostor.scenery.RoofStuff

import scala.collection.immutable.ArraySeq

/** A column, an obelisk or a figure on a pedestal, for a monument of which the map tells a foot and a height and no parts.
 *
 * @param foot metres over the sea
 * @param stone of steps, pedestal and shaft */
final class MonumentMaker(mesh: HouseMesh, house: Building, foot: Double, stone: LinearColor) {
  private val chance = new HouseChance(house.id)
  private val ofStone = HouseCode.of(RoofStuff.Concrete, stone, chance.number)
  private val ofBronze = HouseCode.of(RoofStuff.Paint, LinearColor(0.055, 0.060, 0.045), chance.number)
  private val middle = house.shape.middle
  /** from its middle to a side of the pedestal */
  private val wide = Math.clamp(0.28 * Math.sqrt(house.shape.area), 0.25, 0.09 * house.height + 0.8)
  private val along = house.roofFall

  def add(): Unit = {
    val steps = Math.min(0.45, 0.1 * house.height)
    ring(ofStone, 4, wide * 1.7, wide * 1.7, 0, steps / 2)
    ring(ofStone, 4, wide * 1.35, wide * 1.35, steps / 2, steps)
    val isObelisk = house.role == BuildingRole.Obelisk
    val isColumn = !isObelisk && (house.height > 9 || house.role == BuildingRole.Column)
    if (isObelisk) {
      val base = pedestal(steps, 0.16 * house.height)
      val tip = house.height - 1.1 * wide
      ring(ofStone, 4, 0.72 * wide, 0.5 * wide, base, tip)
      ring(ofStone, 4, 0.5 * wide, 0.01, tip, house.height)
    } else if (isColumn) {
      val base = pedestal(steps, 0.2 * house.height)
      val top = house.height - Math.min(3.2, 0.2 * house.height)
      ring(ofStone, 12, 0.62 * wide, 0.5 * wide, base, top - 0.5 * wide)
      ring(ofStone, 4, 0.55 * wide, 0.8 * wide, top - 0.5 * wide, top)
      figure(top, house.height)
    } else figure(pedestal(steps, Math.max(0.5 * house.height, house.height - 4)), house.height)
  }

  /** @return where it ends */
  private def pedestal(from: Double, to: Double): Double = {
    val ledge = Math.min(0.18, 0.15 * (to - from))
    ring(ofStone, 4, wide, 0.94 * wide, from, to - ledge)
    ring(ofStone, 4, 1.1 * wide, 1.1 * wide, to - ledge, to)
    to
  }

  /** a man in a long coat */
  private def figure(from: Double, to: Double): Unit = {
    val tall = to - from
    def at(share: Double): Double = from + share * tall

    ring(ofBronze, 6, 0.17 * tall, 0.13 * tall, at(0), at(0.45))
    ring(ofBronze, 6, 0.13 * tall, 0.17 * tall, at(0.45), at(0.76))
    ring(ofBronze, 6, 0.17 * tall, 0.05 * tall, at(0.76), at(0.84))
    ring(ofBronze, 6, 0.055 * tall, 0.075 * tall, at(0.83), at(0.93))
    ring(ofBronze, 6, 0.075 * tall, 0.02 * tall, at(0.93), at(1))
  }

  /** A piece with so many sides and a lid, heights over the foot; `low` and `high` from its middle to a side of a square one. */
  private def ring(code: HouseCode, sides: Int, low: Double, high: Double, from: Double, to: Double): Unit = {
    def corner(i: Int, reach: Double, y: Double): Pga3dPoint = {
      val angle = (i + 0.5) * 2 * Math.PI / sides
      val far = reach / Math.cos(Math.PI / sides)
      val off = along * (far * Math.cos(angle)) + along.right * (far * Math.sin(angle))
      Pga3dPoint(middle.x + off.x, foot + y, middle.z + off.z)
    }
    for (i <- 0 until sides) mesh.face(code, corner(i + 1, low, from), corner(i, low, from), corner(i, high, to), corner(i + 1, high, to))
    mesh.face(code, ArraySeq.tabulate(sides)(i => corner(sides - i, high, to))*)
  }
}


object MonumentMaker {
  /** whether its form is not on the map: no parts, no roof, higher than a stone to sit on, and no gate or wall of names */
  def isFor(house: Building): Boolean = house.kind == BuildingKind.Monument && house.id == house.whole && house.roof == RoofShape.Flat && house.minHeight == 0 && house.height > 2 && house.shape.area < 60 && house.shape.contains(house.shape.middle.x, house.shape.middle.z)
}
