package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** A straight front of a house. `u` is metres to the right of who looks at it, `out` metres towards them.
 *
 * @param left, right how what is before or behind the front meets that of the next wall */
final class Wall(val from: Pga3dPoint, val to: Pga3dPoint, val left: WallEnd = WallEnd.straight, val right: WallEnd = WallEnd.straight) {
  val length: Double = (to - from).norm
  val along: Pga3dVector = (to - from) / length
  val outwards: Pga3dVector = Outline.outwards(along)

  def at(u: Double, y: Double, out: Double = 0): Pga3dPoint = from + along * u + Pga3dVector(0, y, 0) + outwards * out

  /** where a thing that is `out` before the wall begins and ends */
  def start(out: Double): Double = left.inwards(out)

  def end(out: Double): Double = length - right.inwards(out)

  /** radians to the right of +z, of what looks out of it */
  def yaw: Double = Math.atan2(-outwards.x, outwards.z)
}


/** @param lean   metres that a front loses at this end for each metre behind it
 * @param behind the same beyond the ridge of the roof, where a corner that was cut off is whole again */
final case class WallEnd(lean: Double, behind: Double) derives CanEqual {
  def inwards(out: Double): Double = {
    if (out >= -Wall.ridge) -out * lean
    else Wall.ridge * lean + (-out - Wall.ridge) * behind
  }
}


object WallEnd {
  val straight: WallEnd = WallEnd(0, 0)
}


object Wall {
  given CanEqual[Wall | Null, Wall | Null] = CanEqual.derived

  /** metres from a front to the ridge of its roof; as many more to the yard */
  val ridge = 5.0
  val depth: Double = 2 * ridge
  /** a smaller turn is no corner */
  private val leastTurn = Math.toRadians(25)

  /** The fronts around a block, each corner cut off so that its roof comes to a point at the ridge.
   *
   * @return for each side the wall that cuts the corner before it, or null, and that of the side itself */
  def around(block: Outline): ArraySeq[(corner: Wall | Null, side: Wall)] = {
    def isCut(i: Int): Boolean = block.turn(i) > leastTurn

    def cut(i: Int): Double = if (isCut(i)) ridge * (Math.tan(block.turn(i) / 2) - Math.tan(block.turn(i) / 4)) else 0

    def end(i: Int): WallEnd = {
      val whole = Math.tan(block.turn(i) / 2)
      WallEnd(if (isCut(i)) Math.tan(block.turn(i) / 4) else whole, whole)
    }

    ArraySeq.tabulate(block.size) { i =>
      val from = block.corner(i) + block.along(i) * cut(i)
      val corner = if (isCut(i)) new Wall(block.corner(i) - block.along(i - 1) * cut(i), from, end(i), end(i)) else null
      (corner = corner, side = new Wall(from, block.corner(i + 1) - block.along(i) * cut(i + 1), end(i), end(i + 1)))
    }
  }
}
