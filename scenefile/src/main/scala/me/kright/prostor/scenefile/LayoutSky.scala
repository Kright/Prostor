package me.kright.prostor.scenefile

import me.kright.prostor.scenefile.LayoutJson.given

/** Where the sun, the moon and the stars stand, as of `Heavens.over`.
 *
 * @param latitude radians to the north
 * @param day      of the year, from 1
 * @param hour     12 when the sun is at its highest */
final case class LayoutSky(latitude: Double, day: Int, hour: Double) extends LayoutLine derives CanEqual {
  LayoutChecks.check(Math.abs(latitude) <= Math.PI / 2)(s"a sky over the latitude $latitude: radians, within ±π / 2")
  LayoutChecks.check(day >= 1 && day <= 366)(s"a sky of the day $day: from 1 to 366")
  LayoutChecks.check(hour >= 0 && hour <= 24)(s"a sky of the hour $hour: from 0 to 24")

  protected override def write: String = LayoutJson.write(SkyLine(this))
}


object LayoutSky {
  given CanEqual[LayoutSky | Null, Null] = CanEqual.derived
}


/** `{"sky":{…}}` */
private final case class SkyLine(sky: LayoutSky)
