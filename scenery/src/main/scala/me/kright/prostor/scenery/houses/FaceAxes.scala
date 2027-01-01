package me.kright.prostor.scenery.houses

import me.kright.gametools.pga3d.Pga3dVector

/** To the right and up on a face, for who looks at it; of a level one to the east and the north. */
final class FaceAxes(normal: Pga3dVector) {
  val right: Pga3dVector = if (Math.abs(normal.y) > 0.999) Pga3dVector(1, 0, 0) else Pga3dVector.crossRightHanded(Pga3dVector(0, 1, 0), normal).normalizedByNorm
  val upwards: Pga3dVector = Pga3dVector.crossRightHanded(normal, right)

  def along(way: Pga3dVector): Double = way.x * right.x + way.y * right.y + way.z * right.z

  def up(way: Pga3dVector): Double = way.x * upwards.x + way.y * upwards.y + way.z * upwards.z
}
