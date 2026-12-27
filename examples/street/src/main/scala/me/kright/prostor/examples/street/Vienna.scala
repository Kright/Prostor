package me.kright.prostor.examples.street

import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}
import me.kright.prostor.stars.{BrightStars, MoonFace}

/** Where and on which day the examples are: midsummer. */
object Vienna {
  /** by the sun, from the hour of the clocks there: in summer they are ahead of it */
  def solar(hour: Double): Double = hour - 0.94

  /** @param hour of the clocks there, 20.5 is half past eight in the evening
   * @param clouds null for a sky that never has any */
  def sky(hour: Double, clouds: Clouds | Null = null): EarthSky = {
    val clock = new SkyClock(latitude = 0.841, dayOfYear = 172, solarHour = solar(hour))
    new EarthSky(clock, clouds = clouds, stars = BrightStars.load(), moonMap = MoonFace.load())
  }
}
