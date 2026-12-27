package me.kright.prostor.sky

/** The place and the time of an [[EarthSky]]: `Heavens.over` that goes on by itself. Plain numbers, which the program may change at any time, and the `SkyPanel` of `prostor-engine` for the user.
 *
 * @param latitude  radians to the north
 * @param dayOfYear 1 is the first of January
 * @param solarHour from 0 to 24, 12 when the sun is at its highest; what is outside goes into other days at the next [[advance]]
 * @param pace      seconds of the sky in one second: 1 is a real day, 60 a day of 24 minutes, 0 stands
 * @param moonPhase the share of its month that has gone, 0.5 is full; null for the moon of the almanac */
final class SkyClock(var latitude: Double, var dayOfYear: Int, var solarHour: Double, var pace: Double = 1, var moonPhase: Double | Null = null) {
  /** The user has set the time by hand, and a program with an hour of its own leaves it to them: `if (!clock.isByHand) clock.solarHour = …`. The panel says so and gives it back. */
  var isByHand = false

  private var known: Heavens | Null = null
  private var knownLatitude, knownHour = 0.0
  private var knownDay = 0
  private var knownPhase: Double | Null = null

  /** by seconds of the program; called by [[EarthSky.advance]] */
  def advance(seconds: Double): Unit = {
    solarHour += seconds * pace / 3600
    val days = Math.floor(solarHour / 24).toInt
    solarHour -= 24 * days
    dayOfYear += days
  }

  private def isKnownPhase: Boolean = {
    val (phase, last) = (moonPhase, knownPhase)
    if (phase == null || last == null) phase == null && last == null else phase == last
  }

  def heavens: Heavens = {
    val last = known
    if (last != null && latitude == knownLatitude && dayOfYear == knownDay && solarHour == knownHour && isKnownPhase) return last

    val phase = moonPhase
    val ofAlmanac = Heavens.over(latitude, dayOfYear, solarHour)
    val now = if (phase == null) ofAlmanac else ofAlmanac.withMoon(phase)
    known = now
    knownLatitude = latitude
    knownDay = dayOfYear
    knownHour = solarHour
    knownPhase = phase
    now
  }
}


object SkyClock {
  /** where there may be none too */
  given CanEqual[SkyClock | Null, SkyClock | Null] = CanEqual.derived
}
