package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** What stands over a place at a moment, in the axes of the world: x to the east, y up, z to the south.
 *
 * @param sun         a unit vector
 * @param planets     those of [[BrightPlanet]] in its order, at the equator of J2000, as stars are
 * @param fromEquator turns what is at the equator of J2000, stars and planets, into the world */
final case class Heavens(sun: Pga3dVector,
                         moon: Moon | Null = null,
                         planets: ArraySeq[Star] = ArraySeq.empty,
                         fromEquator: Pga3dRotor = Pga3dRotor.id) derives CanEqual {
  private[sky] def towardsMoon: Pga3dVector | Null = {
    val shining = moon
    if (shining == null) null else shining.towards
  }

  /** The same sky with another moon, which stands on the way of the sun and does not sway.
   *
   * @param phase the share of its month that has gone: 0 is new, 0.25 the first quarter, 0.5 full, 0.75 the last quarter */
  def withMoon(phase: Double): Heavens = {
    val pole = fromEquator.sandwich(Ecliptic.toEquatorOfJ2000.axisZ)
    val ahead = Pga3dVector.crossRightHanded(pole, sun).normalizedByNorm
    val towards = (sun * Math.cos(2 * Math.PI * phase) + ahead * Math.sin(2 * Math.PI * phase)).normalizedByNorm
    copy(moon = Moon.facing(towards, north = pole))
  }
}


object Heavens {
  /** The sky over a latitude by the time of the year and by the sun: no longitude, zone or date to know. It is that of the year 2026, its
   * planets and moon too; [[Heavens.withMoon]] gives the moon one likes better.
   *
   * @param latitude  radians to the north
   * @param dayOfYear 1 is the first of January; 366 and more go on into the next years
   * @param solarHour 12 when the sun is at its highest, 0 or 24 at midnight; it may go over 24, into the next days */
  def over(latitude: Double, dayOfYear: Int, solarHour: Double): Heavens = {
    val days = Almanac.newYearOf2026 + dayOfYear - 1 + solarHour / 24
    Almanac(latitude, Almanac.longitudeWhere(days, solarHour)).at(days)
  }
}
