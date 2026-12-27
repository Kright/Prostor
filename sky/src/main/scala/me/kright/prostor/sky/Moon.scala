package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}

/** @param towards from the eye to its middle, a unit vector of the world
 * @param turn    from its own axes into the world: x goes out of the middle of the side we see, z to its north pole, y to its east, where the
 *                Sea of Crises is */
final case class Moon(towards: Pga3dVector, turn: Pga3dRotor) derives CanEqual


object Moon {
  /** With the middle of its near side to the eye.
   *
   * @param north where its north pole is, roughly: a vector of the world aside from `towards` */
  def facing(towards: Pga3dVector, north: Pga3dVector): Moon = {
    val toEye = -towards
    val east = Pga3dVector.crossRightHanded(north, toEye).normalizedByNorm
    Moon(towards, Pga3dRotor.fromAxes(axisX = toEye, axisY = east, axisZ = Pga3dVector.crossRightHanded(toEye, east)))
  }
}
