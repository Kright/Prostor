package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}

import java.time.Instant
import scala.collection.immutable.ArraySeq

/** What stands where over a place of the Earth, by short formulas good from 1950 to 2050. Those of the sun and the moon are of the
 * Astronomical Almanac, sections C and D. Where bodies stand, not where the air shows them: that is by the [[Planet]] of a sky.
 *
 * @param latitude  to the north, radians
 * @param longitude to the east, radians */
final case class Almanac(latitude: Double, longitude: Double) derives CanEqual {
  require(Math.abs(latitude) <= Math.PI / 2, s"a latitude of $latitude radians is over the pole")

  def at(moment: Instant): Heavens = at(Almanac.daysSince2000(moment))

  private[sky] def at(days: Double): Heavens = {
    val turn = fromEquatorOfDate(days)
    Heavens(
      sun = turn.sandwich(Almanac.sun(days)).normalizedByNorm,
      moon = Moon(fromSurface(turn, days), turn.geometric(Almanac.turnOfMoon(days)).normalizedByNorm),
      planets = ArraySeq.from(BrightPlanet.values.map(_.at(days / 36525))),
      fromEquator = turn.geometric(Almanac.precession(days / 36525)).normalizedByNorm)
  }

  /** seen from the middle of the Earth the moon stands up to a degree higher */
  private def fromSurface(turn: Pga3dRotor, days: Double): Pga3dVector = {
    (turn.sandwich(Almanac.moon(days)) - Pga3dVector(0, Math.sin(Almanac.parallaxOfMoon(days)), 0)).normalizedByNorm
  }

  /** the Earth turns */
  private def fromEquatorOfDate(days: Double): Pga3dRotor = {
    val turned = Almanac.siderealAngle(days) + longitude
    val east = Pga3dVector(1, 0, 0)
    val meridian = Pga3dVector(0, Math.cos(latitude), Math.sin(latitude))
    Pga3dRotor.fromAxes(
      axisX = meridian * Math.cos(turned) - east * Math.sin(turned),
      axisY = meridian * Math.sin(turned) + east * Math.cos(turned),
      axisZ = Pga3dVector(0, Math.sin(latitude), -Math.cos(latitude)))
  }
}


object Almanac {
  /** as [[daysSince2000]] of its midnight */
  private[sky] val newYearOf2026: Double = 9496.5

  /** where the sun has gone through the highest place so many hours ago */
  private[sky] def longitudeWhere(days: Double, solarHour: Double): Double = {
    val ofSun = sun(days)
    val overGreenwich = siderealAngle(days) - Math.atan2(ofSun.y, ofSun.x)
    Math.IEEEremainder((solarHour - 12) * Math.PI / 12 - overGreenwich, 2 * Math.PI)
  }

  private def daysSince2000(moment: Instant): Double = {
    (moment.getEpochSecond - 946_728_000L + moment.getNano * 1e-9) / 86_400
  }

  /** of Greenwich */
  private def siderealAngle(days: Double): Double = Math.toRadians((280.46061837 + 360.98564736629 * days) % 360)

  private def toEquatorOfDate(days: Double): Pga3dRotor = Ecliptic.toEquator(Math.toRadians(23.439 - 0.0000004 * days))

  /** from the middle of the Earth, at the equator of the date */
  private def sun(days: Double): Pga3dVector = {
    val anomaly = Math.toRadians(357.528 + 0.9856003 * days)
    val longitude = 280.460 + 0.9856474 * days + 1.915 * Math.sin(anomaly) + 0.020 * Math.sin(2 * anomaly)
    toEquatorOfDate(days).sandwich(Star.towards(Math.toRadians(longitude), 0))
  }

  private def moon(days: Double): Pga3dVector = {
    val centuries = days / 36525
    val longitude = 218.32 + 481267.881 * centuries + 6.29 * sine(135.0, 477198.87, centuries) - 1.27 * sine(259.3, -413335.36, centuries) +
      0.66 * sine(235.7, 890534.22, centuries) + 0.21 * sine(269.9, 954397.74, centuries) - 0.19 * sine(357.5, 35999.05, centuries) -
      0.11 * sine(186.5, 966404.03, centuries)
    val latitude = 5.13 * sine(93.3, 483202.02, centuries) + 0.28 * sine(228.2, 960400.89, centuries) - 0.28 * sine(318.3, 6003.15, centuries) -
      0.17 * sine(217.6, -407332.21, centuries)
    toEquatorOfDate(days).sandwich(Star.towards(Math.toRadians(longitude), Math.toRadians(latitude)))
  }

  /** From its own axes to the equator of the date, by the laws of Cassini: it turns as evenly as it goes around, and its equator leans by 1.54 degrees
   * to the ecliptic, along the line where its way crosses that. So it sways for us by 8 degrees; its own wobble of 0.04 is left out. The angles are of
   * Meeus, Astronomical Algorithms, chapters 47 and 53. */
  private def turnOfMoon(days: Double): Pga3dRotor = {
    val centuries = days / 36525
    val node = Math.toRadians((125.0445479 - 1934.1362891 * centuries) % 360)
    val fromNode = Math.toRadians((93.2720950 + 483202.0175233 * centuries) % 360)
    toEquatorOfDate(days).geometric(aroundPole(node)).geometric(Ecliptic.toEquator(Math.toRadians(-1.54242))).geometric(aroundPole(fromNode + Math.PI))
  }

  /** the radius of the Earth seen from the moon */
  private def parallaxOfMoon(days: Double): Double = {
    val centuries = days / 36525
    Math.toRadians(0.9508 + 0.0518 * sine(225.0, 477198.87, centuries) + 0.0095 * sine(349.3, -413335.36, centuries) +
      0.0078 * sine(325.7, 890534.22, centuries) + 0.0028 * sine(359.9, 954397.74, centuries))
  }

  private def sine(from: Double, turn: Double, centuries: Double): Double = Math.sin(Math.toRadians(from + turn * centuries))

  /** The pole of the Earth goes around that of the ecliptic in 26 000 years: from the equator of J2000 to that of the date, by the angles of the
   * International Astronomical Union, 1976. */
  private def precession(centuries: Double): Pga3dRotor = {
    def angle(first: Double, second: Double, third: Double): Double = Math.toRadians((first + (second + third * centuries) * centuries) * centuries / 3600)

    val zeta = angle(2306.2181, 0.30188, 0.017998)
    val z = angle(2306.2181, 1.09468, 0.018203)
    val theta = angle(2004.3109, -0.42665, -0.041833)
    aroundPole(z).geometric(Pga3dRotor.rotation(from = Pga3dVector(1, 0, 0), to = Pga3dVector(Math.cos(theta), 0, Math.sin(theta)))).geometric(aroundPole(zeta))
  }

  private def aroundPole(angle: Double): Pga3dRotor =
    Pga3dRotor.fromAxes(axisX = Star.towards(angle, 0), axisY = Star.towards(angle + Math.PI / 2, 0), axisZ = Pga3dVector(0, 0, 1))
}
