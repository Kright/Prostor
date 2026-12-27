package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}

private[sky] object Ecliptic {
  val toEquatorOfJ2000: Pga3dRotor = toEquator(Math.toRadians(23.43928))

  /** both have x to the equinox and z to their north pole */
  def toEquator(tilt: Double): Pga3dRotor = Pga3dRotor.rotation(from = Pga3dVector(0, 1, 0), to = Pga3dVector(0, Math.cos(tilt), Math.sin(tilt)))
}
