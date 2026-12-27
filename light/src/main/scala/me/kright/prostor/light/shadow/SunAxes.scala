package me.kright.prostor.light.shadow

import me.kright.gametools.pga3d.Pga3dVector

/** Along the light and across it, as the texels of its maps go: `right` and `down`.
 *
 * @param towards to the light, a unit vector */
private[light] final class SunAxes(val towards: Pga3dVector) {
  val right: Pga3dVector = {
    val up = if (Math.abs(towards.y) < 0.95) Pga3dVector(0, 1, 0) else Pga3dVector(0, 0, 1)
    Pga3dVector.crossRightHanded(up, towards).normalizedByNorm
  }
  val down: Pga3dVector = Pga3dVector.crossRightHanded(right, towards)
}


private[light] object SunAxes {
  /** between unit vectors, radians; of a small one */
  inline def angle(a: Pga3dVector, b: Pga3dVector): Double = {
    val (x, y, z) = (a.x - b.x, a.y - b.y, a.z - b.z)
    Math.sqrt(x * x + y * y + z * z)
  }
}
