package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector

/** The planets an eye sees well.
 *
 * @param colorIndex B − V, by Mallama, Krobusek and Pavlov, 2017 */
enum BrightPlanet(private[sky] val orbit: Orbit, val colorIndex: Double) derives CanEqual {
  case Mercury extends BrightPlanet(Orbit(
    OrbitElements(0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593),
    OrbitElements(0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081)), colorIndex = 0.97)
  case Venus extends BrightPlanet(Orbit(
    OrbitElements(0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255),
    OrbitElements(0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418)), colorIndex = 0.81)
  case Mars extends BrightPlanet(Orbit(
    OrbitElements(1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891),
    OrbitElements(0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343)), colorIndex = 1.43)
  case Jupiter extends BrightPlanet(Orbit(
    OrbitElements(5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909),
    OrbitElements(-0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106)), colorIndex = 0.87)
  case Saturn extends BrightPlanet(Orbit(
    OrbitElements(9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448),
    OrbitElements(-0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794)), colorIndex = 1.09)

  /** as it is seen from the middle of the Earth
   *
   * @param centuries since the noon of 2000-01-01 */
  def at(centuries: Double): Star = {
    val earth = BrightPlanet.ofEarth.at(centuries)
    val away = (orbit.at(centuries) - earth).norm
    val fromSun = orbit.at(centuries - away * BrightPlanet.centuriesOfLightInAu)
    val fromEarth = fromSun - earth
    val towards = fromEarth.normalizedByNorm
    val phase = Math.toDegrees(Math.acos(Math.clamp(towards antiDotI fromSun.normalizedByNorm, -1.0, 1.0)))
    val magnitude = magnitudeAtOneAu(phase, towards) + 5 * Math.log10(fromSun.norm * fromEarth.norm)
    Star(Ecliptic.toEquatorOfJ2000.sandwich(towards), Star.light(magnitude, colorIndex))
  }

  /** After Mallama and Hilton, Computing Apparent Planetary Magnitudes for The Astronomical Almanac, 2018, without the turning of Mars.
   *
   * @param phase degrees from the sun to the Earth, seen from the planet */
  private def magnitudeAtOneAu(phase: Double, towards: Pga3dVector): Double = this match {
    case Mercury =>
      -0.613 + phase * (6.3280e-2 + phase * (-1.6336e-3 + phase * (3.3644e-5 + phase * (-3.4265e-7 + phase * (1.6893e-9 - phase * 3.0334e-12)))))
    case Venus =>
      if (phase < 163.7) -4.384 + phase * (-1.044e-3 + phase * (3.687e-4 + phase * (-2.814e-6 + phase * 8.938e-9)))
      else 236.05828 + phase * (-2.81914 + phase * 8.39034e-3)
    case Mars => -1.601 + phase * (2.267e-2 - phase * 1.302e-4)
    case Jupiter => -9.395 + phase * (-3.7e-4 + phase * 6.16e-4)
    case Saturn =>
      // the sine of the angle at which the rings are open to the Earth; from the sun it is the same to 6 degrees
      val open = Math.abs(towards antiDotI BrightPlanet.poleOfSaturn)
      -8.914 - 1.825 * open + 0.026 * phase - 0.378 * open * Math.exp(-2.25 * phase)
  }
}


object BrightPlanet {
  private val centuriesOfLightInAu = 499.005 / 86_400 / 36_525

  /** of the Earth and the moon together, 4700 km from the Earth: 0.007 of a degree of Venus at its nearest */
  private[sky] val ofEarth: Orbit = Orbit(
    OrbitElements(1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0),
    OrbitElements(0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0))

  /** on the ecliptic; at the equator its right ascension is 40.589 degrees, its declination 83.537 */
  private val poleOfSaturn: Pga3dVector =
    Ecliptic.toEquatorOfJ2000.reverse.sandwich(Star.towards(Math.toRadians(40.589), Math.toRadians(83.537)))
}
