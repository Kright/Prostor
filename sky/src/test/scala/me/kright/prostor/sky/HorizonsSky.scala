package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector

object HorizonsSky {
  /** degrees; x is east, z is south; an azimuth goes from the north to the east */
  def direction(azimuth: Double, elevation: Double): Pga3dVector = {
    val a = Math.toRadians(azimuth)
    val e = Math.toRadians(elevation)
    Pga3dVector(Math.cos(e) * Math.sin(a), Math.sin(e), -Math.cos(e) * Math.cos(a))
  }

  def degreesBetween(a: Pga3dVector, b: Pga3dVector): Double = Math.toDegrees(2 * Math.asin(Math.min((a - b).norm / 2, 1)))
}
