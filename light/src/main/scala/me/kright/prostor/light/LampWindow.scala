package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.Pga3dVector

/** The [[BeamSides]] of a lamp in the world. All is 0 for a lamp that has none, or one so wide that its map has six faces.
 *
 * @param toLeft the unit vector that `left` and `right` are along */
final case class LampWindow(toLeft: Pga3dVector, left: Double, right: Double, bottom: Double, top: Double) derives FlatDoubleSerializer {
  inline def isThere: Boolean = left + right > 0

  inline def isSame(other: LampWindow): Boolean = {
    toLeft.x == other.toLeft.x && toLeft.y == other.toLeft.y && toLeft.z == other.toLeft.z &&
      left == other.left && right == other.right && bottom == other.bottom && top == other.top
  }
}


object LampWindow {
  val none: LampWindow = LampWindow(Pga3dVector.zero, 0, 0, 0, 0)

  /** it makes no object if it is put into an array */
  inline def of(beam: Beam, toLeft: Pga3dVector): LampWindow = {
    val sides = beam.litSides
    LampWindow(toLeft * (if (sides.width > 0) 1.0 else 0.0), sides.left, sides.right, sides.bottom, sides.top)
  }
}
