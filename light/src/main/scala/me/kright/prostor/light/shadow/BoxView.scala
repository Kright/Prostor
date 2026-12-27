package me.kright.prostor.light.shadow

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** A named box in the world and the light it is seen from.
 *
 * @param x       unit axes of the box, `x`, `y` and `z`
 * @param half    of its size along them, metres
 * @param right   as the texels of its map go, `right` and `down`, across the light
 * @param towards the light */
private[light] final case class BoxView(center: Pga3dPoint, x: Pga3dVector, y: Pga3dVector, z: Pga3dVector, half: Pga3dVector,
                                        right: Pga3dVector, down: Pga3dVector, towards: Pga3dVector) derives FlatDoubleSerializer {
  // by numbers: `==` takes an object, and where HotSpot does not inline it both sides are allocated
  def isPlacedAs(other: BoxView): Boolean = {
    isSame(center.toVectorUnsafe, other.center.toVectorUnsafe) && isSame(x, other.x) && isSame(y, other.y) && isSame(z, other.z) && isSame(half, other.half)
  }

  private inline def isSame(a: Pga3dVector, b: Pga3dVector): Boolean = a.x == b.x && a.y == b.y && a.z == b.z
}
