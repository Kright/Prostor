package me.kright.prostor.sky

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Illuminance

/** A light in the sky that has no size: a star or a planet.
 *
 * @param towards a unit vector at the equator of J2000: x to the equinox, z to the north pole, y to a right ascension of 6 hours
 * @param light   above the air, on a surface that faces it */
final case class Star(towards: Pga3dVector, light: Illuminance) derives CanEqual, FlatDoubleSerializer


object Star {
  /** by what catalogues tell
   *
   * @param rightAscension radians, as `declination`, of J2000
   * @param magnitude      in the band V
   * @param colorIndex     B − V: -0.3 is blue, 0.65 the sun, 1.8 red */
  def of(rightAscension: Double, declination: Double, magnitude: Double, colorIndex: Double): Star = {
    Star(towards(rightAscension, declination), light(magnitude, colorIndex))
  }

  def towards(rightAscension: Double, declination: Double): Pga3dVector = {
    Pga3dVector(Math.cos(declination) * Math.cos(rightAscension), Math.cos(declination) * Math.sin(rightAscension), Math.sin(declination))
  }

  /** The magnitude 0 is 2.54e-6 lux above the air (Allen, Astrophysical Quantities), so the sun of -26.74 is 126 000. */
  def light(magnitude: Double, colorIndex: Double): Illuminance = {
    Illuminance.ofKelvin(Math.clamp(kelvin(colorIndex), 1667.0, 25_000.0), lux = 2.54e-6 * Math.pow(10, -0.4 * magnitude))
  }

  /** Ballesteros, New insights into black bodies, 2012 */
  private def kelvin(colorIndex: Double): Double = {
    val c = 0.92 * Math.max(colorIndex, -0.5)
    4600 * (1 / (c + 1.7) + 1 / (c + 0.62))
  }
}
